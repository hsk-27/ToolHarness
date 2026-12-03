package com.toolharness.conversation.dto;

import com.toolharness.conversation.Conversation;
import com.toolharness.conversation.Message;
import com.toolharness.conversation.MessageRole;
import com.toolharness.execution.dto.ExecutionResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ConversationResponse(
        UUID id,
        UUID tenantId,
        UUID userId,
        String title,
        Instant createdAt,
        Instant updatedAt,
        List<MessageItem> messages,
        List<ExecutionResponse> executions
) {
    public static ConversationResponse summary(Conversation c) {
        return new ConversationResponse(
                c.getId(), c.getTenantId(), c.getUserId(), c.getTitle(),
                c.getCreatedAt(), c.getUpdatedAt(), List.of(), List.of()
        );
    }

    public static ConversationResponse detail(
            Conversation c,
            List<Message> messages,
            List<ExecutionResponse> executions
    ) {
        return new ConversationResponse(
                c.getId(), c.getTenantId(), c.getUserId(), c.getTitle(),
                c.getCreatedAt(), c.getUpdatedAt(),
                messages.stream().map(MessageItem::from).toList(),
                executions
        );
    }

    public record MessageItem(
            UUID id,
            MessageRole senderRole,
            String content,
            Instant createdAt
    ) {
        public static MessageItem from(Message m) {
            return new MessageItem(m.getId(), m.getSenderRole(), m.getContent(), m.getCreatedAt());
        }
    }
}
