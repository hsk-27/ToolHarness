package com.toolharness.conversation;

import com.toolharness.ai.AIProvider;
import com.toolharness.ai.AIProvider.AIChatMessage;
import com.toolharness.ai.AIProvider.AIProviderRequest;
import com.toolharness.ai.AIProvider.AIProviderResponse;
import com.toolharness.ai.AIProvider.AIToolDescriptor;
import com.toolharness.ai.AIProvider.ProposedToolCall;
import com.toolharness.config.ToolHarnessProperties;
import com.toolharness.conversation.dto.ConversationResponse;
import com.toolharness.conversation.dto.SendMessageResponse;
import com.toolharness.exception.ToolHarnessException;
import com.toolharness.execution.ExecutionService;
import com.toolharness.execution.ExecutionStatus;
import com.toolharness.execution.ToolExecutionRepository;
import com.toolharness.execution.dto.ExecutionResponse;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolRegistryService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConversationService {

    private static final int MAX_CALLS_PER_ROUND = 5;

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final ToolExecutionRepository executionRepository;
    private final ToolRegistryService toolRegistryService;
    private final ExecutionService executionService;
    private final AIProvider aiProvider;
    private final ToolHarnessProperties properties;

    public ConversationService(
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            ToolExecutionRepository executionRepository,
            ToolRegistryService toolRegistryService,
            ExecutionService executionService,
            AIProvider aiProvider,
            ToolHarnessProperties properties
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.executionRepository = executionRepository;
        this.toolRegistryService = toolRegistryService;
        this.executionService = executionService;
        this.aiProvider = aiProvider;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public List<ConversationResponse> listConversations(AuthenticatedUser user) {
        return conversationRepository.findByTenantIdAndUserIdOrderByUpdatedAtDesc(user.tenantId(), user.userId())
                .stream()
                .map(ConversationResponse::summary)
                .toList();
    }

    @Transactional
    public ConversationResponse createConversation(AuthenticatedUser user, String title) {
        Conversation conv = new Conversation();
        conv.setTenantId(user.tenantId());
        conv.setUserId(user.userId());
        conv.setTitle(title != null && !title.isBlank() ? title.trim() : "New Governance Session");
        conv = conversationRepository.save(conv);
        return ConversationResponse.summary(conv);
    }

    @Transactional(readOnly = true)
    public ConversationResponse getConversation(AuthenticatedUser user, UUID conversationId) {
        Conversation conv = conversationRepository.findByIdAndTenantIdAndUserId(conversationId, user.tenantId(), user.userId())
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", "Conversation not found"));

        List<Message> messages = messageRepository.findByTenantIdAndConversationIdOrderByCreatedAtAsc(user.tenantId(), conversationId);
        List<ExecutionResponse> executions = executionRepository
                .findByTenantIdAndConversationIdOrderByCreatedAtAsc(user.tenantId(), conversationId)
                .stream()
                .map(executionService::toResponse)
                .toList();

        return ConversationResponse.detail(conv, messages, executions);
    }

    /**
     * Orchestrates one user turn through the AI provider and bounded backend governance loop.
     * Deliberately NOT annotated @Transactional so external AI HTTP calls do not hold DB transactions open.
     */
    public SendMessageResponse sendMessage(
            AuthenticatedUser user,
            UUID conversationId,
            String content,
            String idempotencyKey
    ) {
        Conversation conv = conversationRepository
                .findByIdAndTenantIdAndUserId(conversationId, user.tenantId(), user.userId())
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", "Conversation not found"));

        Message userMsg = saveMessage(conv, user.tenantId(), MessageRole.USER, content.trim());

        List<Message> history = messageRepository.findByTenantIdAndConversationIdOrderByCreatedAtAsc(user.tenantId(), conversationId);
        List<AIChatMessage> chatMessages = new ArrayList<>();
        for (Message m : history) {
            chatMessages.add(new AIChatMessage(m.getSenderRole().name().toLowerCase(), m.getContent()));
        }

        List<AIToolDescriptor> availableTools = toolRegistryService.findEnabledToolsForTenant(user.tenantId())
                .stream()
                .map(this::toDescriptor)
                .toList();

        int maxRounds = Math.min(Math.max(properties.ai().maxToolRounds(), 1), 3);
        List<ExecutionResponse> turnExecutions = new ArrayList<>();
        Set<String> seenCallsInTurn = new HashSet<>();
        String finalAssistantText = "";

        for (int round = 1; round <= maxRounds; round++) {
            AIProviderResponse aiResponse = aiProvider.generateResponse(new AIProviderRequest(chatMessages, availableTools));
            List<ProposedToolCall> calls = aiResponse.proposedToolCalls() != null
                    ? aiResponse.proposedToolCalls()
                    : List.of();

            if (calls.isEmpty()) {
                finalAssistantText = aiResponse.assistantText();
                break;
            }

            List<ExecutionResponse> roundExecutions = new ArrayList<>();
            StringBuilder roundSummary = new StringBuilder();
            int processed = 0;

            for (ProposedToolCall call : calls) {
                if (processed >= MAX_CALLS_PER_ROUND) {
                    break;
                }
                String dedupKey = call.toolName() + "::" + (call.rawArgumentsJson() != null ? call.rawArgumentsJson().trim() : "");
                if (!seenCallsInTurn.add(dedupKey)) {
                    roundSummary.append("Duplicate tool proposal '").append(call.toolName()).append("' skipped to prevent loop.\n");
                    continue;
                }

                String callIdempotencyKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                        ? idempotencyKey.trim() + "-r" + round + "-i" + processed
                        : null;

                ExecutionResponse exec = executionService.proposeAndProcess(
                        user,
                        conversationId,
                        userMsg.getId(),
                        call.toolName(),
                        call.rawArgumentsJson(),
                        callIdempotencyKey
                );
                roundExecutions.add(exec);
                turnExecutions.add(exec);
                roundSummary.append(formatExecutionSummary(exec)).append("\n");
                processed++;
            }

            if (roundExecutions.isEmpty()) {
                finalAssistantText = aiResponse.assistantText();
                break;
            }

            chatMessages.add(new AIChatMessage("assistant",
                    aiResponse.assistantText() != null && !aiResponse.assistantText().isBlank()
                            ? aiResponse.assistantText()
                            : "Proposed tool execution."));
            chatMessages.add(new AIChatMessage("tool", roundSummary.toString().trim()));

            if (round == maxRounds) {
                finalAssistantText = roundSummary.toString().trim();
            }
        }

        if (finalAssistantText == null || finalAssistantText.isBlank()) {
            finalAssistantText = turnExecutions.isEmpty()
                    ? "I could not generate a response for that request."
                    : turnExecutions.stream().map(this::formatExecutionSummary).reduce((a, b) -> a + "\n" + b).orElse("");
        }

        Message assistantMsg = saveMessage(conv, user.tenantId(), MessageRole.ASSISTANT, finalAssistantText);
        updateConversationTitleIfDefault(conv, content.trim());

        return new SendMessageResponse(
                ConversationResponse.MessageItem.from(userMsg),
                ConversationResponse.MessageItem.from(assistantMsg),
                turnExecutions,
                aiProvider.providerName()
        );
    }

    @Transactional
    protected Message saveMessage(Conversation conv, UUID tenantId, MessageRole role, String content) {
        Message msg = new Message();
        msg.setConversationId(conv.getId());
        msg.setTenantId(tenantId);
        msg.setSenderRole(role);
        msg.setContent(content);
        Message saved = messageRepository.save(msg);

        conv.setUpdatedAt(Instant.now());
        conversationRepository.save(conv);
        return saved;
    }

    @Transactional
    protected void updateConversationTitleIfDefault(Conversation conv, String firstPrompt) {
        if ("New Governance Session".equals(conv.getTitle()) && !firstPrompt.isBlank()) {
            String title = firstPrompt.length() > 64 ? firstPrompt.substring(0, 61) + "..." : firstPrompt;
            conv.setTitle(title);
            conversationRepository.save(conv);
        }
    }

    private AIToolDescriptor toDescriptor(ToolDefinition t) {
        return new AIToolDescriptor(t.getName(), t.getDescription(), t.getInputSchema());
    }

    private String formatExecutionSummary(ExecutionResponse exec) {
        if (exec.status() == ExecutionStatus.SUCCEEDED) {
            return String.format("Tool `%s` was ALLOWED by policy and SUCCEEDED. Result: %s",
                    exec.toolName(), exec.resultJson());
        }
        if (exec.status() == ExecutionStatus.PENDING_APPROVAL) {
            return String.format("Tool `%s` requires human approval (Policy decision: REQUIRE_APPROVAL). "
                            + "Approval Request ID: %s. Reason: %s",
                    exec.toolName(), exec.approvalId(), exec.policyDecisionReason());
        }
        if (exec.status() == ExecutionStatus.DENIED) {
            return String.format("Tool `%s` was DENIED by backend policy. Reason: %s",
                    exec.toolName(), exec.policyDecisionReason());
        }
        return String.format("Tool `%s` ended with status %s. Details: %s",
                exec.toolName(), exec.status(), exec.errorMessage() != null ? exec.errorMessage() : exec.policyDecisionReason());
    }
}
