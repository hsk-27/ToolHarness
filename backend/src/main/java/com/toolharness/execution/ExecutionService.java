package com.toolharness.execution;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.approval.ApprovalRequest;
import com.toolharness.approval.ApprovalRequestRepository;
import com.toolharness.approval.ApprovalStatus;
import com.toolharness.approval.SnapshotHasher;
import com.toolharness.audit.AuditEventType;
import com.toolharness.audit.AuditService;
import com.toolharness.exception.ToolHarnessException;
import com.toolharness.execution.dto.ExecutionResponse;
import com.toolharness.policy.PolicyDecision;
import com.toolharness.policy.PolicyDecisionRepository;
import com.toolharness.policy.PolicyDecisionType;
import com.toolharness.policy.PolicyEvaluationResult;
import com.toolharness.policy.PolicyEvaluationService;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.tool.JsonSchemaValidationService;
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolDefinitionRepository;
import com.toolharness.tool.ToolExecutionContext;
import com.toolharness.tool.ToolExecutor;
import com.toolharness.tool.ToolExecutorRegistry;
import com.toolharness.user.User;
import com.toolharness.user.UserRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionService.class);

    private final ToolExecutionRepository executionRepository;
    private final ToolDefinitionRepository toolRepository;
    private final ToolExecutorRegistry executorRegistry;
    private final JsonSchemaValidationService schemaValidationService;
    private final PolicyEvaluationService policyEvaluationService;
    private final PolicyDecisionRepository policyDecisionRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final SnapshotHasher snapshotHasher;
    private final AuditService auditService;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public ExecutionService(
            ToolExecutionRepository executionRepository,
            ToolDefinitionRepository toolRepository,
            ToolExecutorRegistry executorRegistry,
            JsonSchemaValidationService schemaValidationService,
            PolicyEvaluationService policyEvaluationService,
            PolicyDecisionRepository policyDecisionRepository,
            ApprovalRequestRepository approvalRepository,
            SnapshotHasher snapshotHasher,
            AuditService auditService,
            UserRepository userRepository,
            ObjectMapper objectMapper
    ) {
        this.executionRepository = executionRepository;
        this.toolRepository = toolRepository;
        this.executorRegistry = executorRegistry;
        this.schemaValidationService = schemaValidationService;
        this.policyEvaluationService = policyEvaluationService;
        this.policyDecisionRepository = policyDecisionRepository;
        this.approvalRepository = approvalRepository;
        this.snapshotHasher = snapshotHasher;
        this.auditService = auditService;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ExecutionResponse proposeAndProcess(
            AuthenticatedUser actor,
            UUID conversationId,
            UUID messageId,
            String toolName,
            String rawArgumentsJson,
            String idempotencyKey
    ) {
        String normalizedKey = (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey.trim();
        if (normalizedKey != null) {
            Optional<ToolExecution> existing = executionRepository.findByTenantIdAndIdempotencyKey(actor.tenantId(), normalizedKey);
            if (existing.isPresent()) {
                return toResponse(existing.get());
            }
        }

        String safeProposedArgs = rawArgumentsJson != null ? rawArgumentsJson : "{}";

        ToolExecution execution = new ToolExecution();
        execution.setTenantId(actor.tenantId());
        execution.setConversationId(conversationId);
        execution.setMessageId(messageId);
        execution.setRequestingUserId(actor.userId());
        execution.setToolName(toolName);
        execution.setIdempotencyKey(normalizedKey);
        execution.setProposedArgumentsJson(safeProposedArgs);
        execution.setStatus(ExecutionStatus.CREATED);
        execution = executionRepository.save(execution);

        auditService.record(
                actor.tenantId(), actor.userId(), actor.email(),
                AuditEventType.TOOL_PROPOSAL_RECEIVED,
                execution.getId(), null, null, toolName, null,
                "Received tool-call proposal for '" + toolName + "'",
                Map.of("conversationId", conversationId != null ? conversationId.toString() : "none")
        );

        Optional<ToolDefinition> toolOpt = toolRepository.findByTenantIdAndName(actor.tenantId(), toolName);
        if (toolOpt.isEmpty()) {
            execution.transitionTo(ExecutionStatus.DENIED);
            execution.setPolicyDecision(PolicyDecisionType.DENY);
            execution.setPolicyDecisionReason("Tool '" + toolName + "' is not registered for this tenant.");
            execution.setPolicyVersion(0);
            execution = executionRepository.save(execution);

            persistPolicyDecision(execution, actor.userId(), PolicyDecisionType.DENY,
                    execution.getPolicyDecisionReason(), null, 0);
            auditService.record(
                    actor.tenantId(), actor.userId(), actor.email(),
                    AuditEventType.POLICY_DECISION_DENY,
                    execution.getId(), null, null, toolName, "DENY",
                    execution.getPolicyDecisionReason(),
                    null
            );
            return toResponse(execution);
        }

        ToolDefinition tool = toolOpt.get();
        execution.setToolId(tool.getId());
        execution.transitionTo(ExecutionStatus.VALIDATING);

        JsonSchemaValidationService.ValidationResult validation =
                schemaValidationService.validate(tool.getInputSchema(), safeProposedArgs);

        if (!validation.valid()) {
            execution.setValidationPassed(false);
            execution.setValidationError(validation.errorSummary());
            execution.transitionTo(ExecutionStatus.FAILED);
            execution.setErrorCode("ARGUMENT_VALIDATION_FAILED");
            execution.setErrorMessage(validation.errorSummary());
            execution = executionRepository.save(execution);

            auditService.record(
                    actor.tenantId(), actor.userId(), actor.email(),
                    AuditEventType.TOOL_VALIDATION_FAILED,
                    execution.getId(), null, tool.getId(), tool.getName(), null,
                    "Argument schema validation failed: " + validation.errorSummary(),
                    Map.of("errors", validation.errors())
            );
            return toResponse(execution);
        }

        execution.setValidationPassed(true);
        execution.setValidatedArgumentsJson(validation.canonicalJson());

        PolicyEvaluationResult policyResult =
                policyEvaluationService.evaluate(actor, tool, validation.parsedArguments());

        execution.setPolicyDecision(policyResult.decision());
        execution.setPolicyDecisionReason(policyResult.reason());
        execution.setPolicyVersion(policyResult.policyVersion());

        persistPolicyDecision(
                execution,
                actor.userId(),
                policyResult.decision(),
                policyResult.reason(),
                policyResult.matchedPolicyId(),
                policyResult.policyVersion()
        );

        auditService.record(
                actor.tenantId(), actor.userId(), actor.email(),
                AuditEventType.POLICY_EVALUATED,
                execution.getId(), null, tool.getId(), tool.getName(), policyResult.decision().name(),
                policyResult.reason(),
                Map.of("policyVersion", policyResult.policyVersion())
        );

        switch (policyResult.decision()) {
            case DENY -> {
                execution.transitionTo(ExecutionStatus.DENIED);
                execution = executionRepository.save(execution);
                auditService.record(
                        actor.tenantId(), actor.userId(), actor.email(),
                        AuditEventType.POLICY_DECISION_DENY,
                        execution.getId(), null, tool.getId(), tool.getName(), "DENY",
                        policyResult.reason(),
                        null
                );
            }
            case REQUIRE_APPROVAL -> {
                execution.transitionTo(ExecutionStatus.PENDING_APPROVAL);
                execution = executionRepository.save(execution);

                String snapshotPayload = snapshotHasher.buildSnapshotPayload(
                        execution.getId(),
                        actor.tenantId(),
                        actor.userId(),
                        tool.getId(),
                        tool.getName(),
                        execution.getValidatedArgumentsJson(),
                        policyResult.policyVersion()
                );
                String snapshotHash = snapshotHasher.sha256(snapshotPayload);

                ApprovalRequest approval = new ApprovalRequest();
                approval.setTenantId(actor.tenantId());
                approval.setExecutionId(execution.getId());
                approval.setRequestingUserId(actor.userId());
                approval.setToolId(tool.getId());
                approval.setToolName(tool.getName());
                approval.setActionDescription(buildActionDescription(tool, validation.parsedArguments()));
                approval.setRiskLevel(tool.getRiskLevel());
                approval.setProposedArgumentsJson(execution.getValidatedArgumentsJson());
                approval.setSnapshotPayload(snapshotPayload);
                approval.setSnapshotHash(snapshotHash);
                approval.setPolicyDecision(PolicyDecisionType.REQUIRE_APPROVAL);
                approval.setPolicyVersion(policyResult.policyVersion());
                approval.setStatus(ApprovalStatus.PENDING);
                approval.setExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS));
                approval = approvalRepository.save(approval);

                auditService.record(
                        actor.tenantId(), actor.userId(), actor.email(),
                        AuditEventType.POLICY_DECISION_REQUIRE_APPROVAL,
                        execution.getId(), approval.getId(), tool.getId(), tool.getName(), "REQUIRE_APPROVAL",
                        policyResult.reason(),
                        Map.of("snapshotHash", snapshotHash)
                );
                auditService.record(
                        actor.tenantId(), actor.userId(), actor.email(),
                        AuditEventType.APPROVAL_REQUESTED,
                        execution.getId(), approval.getId(), tool.getId(), tool.getName(), "REQUIRE_APPROVAL",
                        "Approval request created for '" + tool.getName() + "'",
                        Map.of("snapshotHash", snapshotHash, "policyVersion", policyResult.policyVersion())
                );
            }
            case ALLOW -> {
                auditService.record(
                        actor.tenantId(), actor.userId(), actor.email(),
                        AuditEventType.POLICY_DECISION_ALLOW,
                        execution.getId(), null, tool.getId(), tool.getName(), "ALLOW",
                        policyResult.reason(),
                        null
                );
                execution = runTrustedExecutor(execution, tool, actor.email(), null, validation.parsedArguments());
            }
        }

        return toResponse(execution);
    }

    @Transactional
    public ToolExecution executeApproved(
            ToolExecution execution,
            ToolDefinition tool,
            String approverEmail,
            UUID approverUserId
    ) {
        JsonNode argsNode;
        try {
            argsNode = objectMapper.readTree(execution.getValidatedArgumentsJson());
        } catch (JsonProcessingException ex) {
            execution.transitionTo(ExecutionStatus.FAILED);
            execution.setErrorCode("CORRUPTED_ARGUMENTS");
            execution.setErrorMessage("Persisted validated arguments could not be parsed");
            return executionRepository.save(execution);
        }
        return runTrustedExecutor(execution, tool, approverEmail, approverUserId, argsNode);
    }

    private ToolExecution runTrustedExecutor(
            ToolExecution execution,
            ToolDefinition tool,
            String actorEmail,
            UUID approverUserId,
            JsonNode argsNode
    ) {
        ToolExecutor executor = executorRegistry.findExecutor(tool.getExecutorKey())
                .orElse(null);

        if (executor == null) {
            execution.transitionTo(ExecutionStatus.FAILED);
            execution.setErrorCode("MISSING_TRUSTED_EXECUTOR");
            execution.setErrorMessage("No trusted backend executor is registered for tool '" + tool.getName() + "'");
            execution = executionRepository.save(execution);
            auditService.record(
                    execution.getTenantId(), execution.getRequestingUserId(), actorEmail,
                    AuditEventType.EXECUTION_FAILED,
                    execution.getId(), null, tool.getId(), tool.getName(), null,
                    execution.getErrorMessage(),
                    Map.of("errorCode", "MISSING_TRUSTED_EXECUTOR")
            );
            return execution;
        }

        execution.transitionTo(ExecutionStatus.EXECUTING);
        execution = executionRepository.save(execution);

        auditService.record(
                execution.getTenantId(),
                approverUserId != null ? approverUserId : execution.getRequestingUserId(),
                actorEmail,
                AuditEventType.EXECUTION_STARTED,
                execution.getId(), null, tool.getId(), tool.getName(), null,
                "Started execution of trusted tool '" + tool.getName() + "'",
                null
        );

        try {
            ToolExecutionContext context = new ToolExecutionContext(
                    execution.getTenantId(),
                    execution.getId(),
                    execution.getRequestingUserId(),
                    approverUserId,
                    tool,
                    argsNode
            );
            Map<String, Object> result = executor.execute(context);
            execution.setResultJson(objectMapper.writeValueAsString(result));
            execution.transitionTo(ExecutionStatus.SUCCEEDED);
            execution = executionRepository.save(execution);

            auditService.record(
                    execution.getTenantId(),
                    approverUserId != null ? approverUserId : execution.getRequestingUserId(),
                    actorEmail,
                    AuditEventType.EXECUTION_SUCCEEDED,
                    execution.getId(), null, tool.getId(), tool.getName(), null,
                    "Tool '" + tool.getName() + "' executed successfully",
                    null
            );
        } catch (ToolHarnessException ex) {
            log.warn("Tool execution {} failed with domain error {}: {}", execution.getId(), ex.getCode(), ex.getMessage());
            execution.setErrorCode(ex.getCode());
            execution.setErrorMessage(ex.getMessage());
            execution.transitionTo(ExecutionStatus.FAILED);
            execution = executionRepository.save(execution);

            auditService.record(
                    execution.getTenantId(),
                    approverUserId != null ? approverUserId : execution.getRequestingUserId(),
                    actorEmail,
                    AuditEventType.EXECUTION_FAILED,
                    execution.getId(), null, tool.getId(), tool.getName(), null,
                    "Tool execution failed: " + ex.getMessage(),
                    Map.of("errorCode", ex.getCode())
            );
        } catch (Exception ex) {
            log.error("Unexpected failure during tool execution {}", execution.getId(), ex);
            execution.setErrorCode("EXECUTOR_ERROR");
            execution.setErrorMessage("Tool execution failed due to an internal error");
            execution.transitionTo(ExecutionStatus.FAILED);
            execution = executionRepository.save(execution);

            auditService.record(
                    execution.getTenantId(),
                    approverUserId != null ? approverUserId : execution.getRequestingUserId(),
                    actorEmail,
                    AuditEventType.EXECUTION_FAILED,
                    execution.getId(), null, tool.getId(), tool.getName(), null,
                    "Tool execution failed due to an internal error",
                    Map.of("errorCode", "EXECUTOR_ERROR")
            );
        }

        return execution;
    }

    @Transactional(readOnly = true)
    public Page<ExecutionResponse> searchExecutions(
            UUID tenantId,
            ExecutionStatus status,
            PolicyDecisionType decision,
            String toolName,
            String search,
            Pageable pageable
    ) {
        Specification<ToolExecution> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenantId"), tenantId));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (decision != null) {
                predicates.add(cb.equal(root.get("policyDecision"), decision));
            }
            if (toolName != null && !toolName.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("toolName")), toolName.trim().toLowerCase(Locale.ROOT)));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("toolName")), pattern),
                        cb.like(cb.lower(root.get("proposedArgumentsJson")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Map<UUID, String> usernames = userRepository.findAllByTenantId(tenantId).stream()
                .collect(Collectors.toMap(User::getId, User::getEmail));

        return executionRepository.findAll(spec, pageable).map(e -> {
            UUID approvalId = approvalRepository.findByTenantIdAndExecutionId(tenantId, e.getId())
                    .map(ApprovalRequest::getId)
                    .orElse(null);
            return ExecutionResponse.from(e, usernames.getOrDefault(e.getRequestingUserId(), "unknown"), approvalId);
        });
    }

    @Transactional(readOnly = true)
    public ExecutionResponse getExecution(UUID tenantId, UUID executionId) {
        ToolExecution execution = executionRepository.findByIdAndTenantId(executionId, tenantId)
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "EXECUTION_NOT_FOUND", "Execution not found"));
        return toResponse(execution);
    }

    public ExecutionResponse toResponse(ToolExecution execution) {
        String username = userRepository.findByIdAndTenantIdWithTenant(execution.getRequestingUserId(), execution.getTenantId())
                .map(User::getEmail)
                .orElse("unknown");
        UUID approvalId = approvalRepository.findByTenantIdAndExecutionId(execution.getTenantId(), execution.getId())
                .map(ApprovalRequest::getId)
                .orElse(null);
        return ExecutionResponse.from(execution, username, approvalId);
    }

    private void persistPolicyDecision(
            ToolExecution execution,
            UUID actorUserId,
            PolicyDecisionType decision,
            String reason,
            UUID matchedPolicyId,
            int policyVersion
    ) {
        PolicyDecision pd = new PolicyDecision();
        pd.setTenantId(execution.getTenantId());
        pd.setExecutionId(execution.getId());
        pd.setActorUserId(actorUserId);
        pd.setToolId(execution.getToolId());
        pd.setToolName(execution.getToolName());
        pd.setDecision(decision);
        pd.setReason(reason);
        pd.setMatchedPolicyId(matchedPolicyId);
        pd.setPolicyVersion(policyVersion);
        policyDecisionRepository.save(pd);
    }

    private String buildActionDescription(ToolDefinition tool, JsonNode args) {
        return switch (tool.getName()) {
            case "request_refund" -> String.format(
                    "Simulated refund request of %s for order %s (reason: %s)",
                    args.path("amount").asText(),
                    args.path("orderId").asText(),
                    args.path("reason").asText()
            );
            case "create_support_ticket" -> String.format(
                    "Create %s priority support ticket: %s",
                    args.path("priority").asText("MEDIUM"),
                    args.path("title").asText()
            );
            default -> "Execute tool '" + tool.getDisplayName() + "' with validated arguments";
        };
    }
}
