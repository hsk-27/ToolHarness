package com.toolharness.execution.dto;

import com.toolharness.execution.ExecutionStatus;
import com.toolharness.execution.ToolExecution;
import com.toolharness.policy.PolicyDecisionType;
import java.time.Instant;
import java.util.UUID;

public record ExecutionResponse(
        UUID id,
        UUID tenantId,
        UUID conversationId,
        UUID messageId,
        UUID requestingUserId,
        String requestingUsername,
        UUID toolId,
        String toolName,
        String idempotencyKey,
        String proposedArgumentsJson,
        String validatedArgumentsJson,
        boolean validationPassed,
        String validationError,
        PolicyDecisionType policyDecision,
        String policyDecisionReason,
        Integer policyVersion,
        ExecutionStatus status,
        String resultJson,
        String errorCode,
        String errorMessage,
        UUID approvalId,
        Instant createdAt,
        Instant updatedAt,
        Instant completedAt
) {
    public static ExecutionResponse from(ToolExecution e, String requestingUsername, UUID approvalId) {
        return new ExecutionResponse(
                e.getId(),
                e.getTenantId(),
                e.getConversationId(),
                e.getMessageId(),
                e.getRequestingUserId(),
                requestingUsername,
                e.getToolId(),
                e.getToolName(),
                e.getIdempotencyKey(),
                e.getProposedArgumentsJson(),
                e.getValidatedArgumentsJson(),
                e.isValidationPassed(),
                e.getValidationError(),
                e.getPolicyDecision(),
                e.getPolicyDecisionReason(),
                e.getPolicyVersion(),
                e.getStatus(),
                e.getResultJson(),
                e.getErrorCode(),
                e.getErrorMessage(),
                approvalId,
                e.getCreatedAt(),
                e.getUpdatedAt(),
                e.getCompletedAt()
        );
    }
}
