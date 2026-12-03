package com.toolharness.approval.dto;

import com.toolharness.approval.ApprovalRequest;
import com.toolharness.approval.ApprovalStatus;
import com.toolharness.execution.ExecutionStatus;
import com.toolharness.execution.ToolExecution;
import com.toolharness.policy.PolicyDecisionType;
import com.toolharness.tool.RiskLevel;
import java.time.Instant;
import java.util.UUID;

public record ApprovalResponse(
        UUID id,
        UUID tenantId,
        UUID executionId,
        UUID requestingUserId,
        String requestingUsername,
        UUID toolId,
        String toolName,
        String actionDescription,
        RiskLevel riskLevel,
        String proposedArgumentsJson,
        String snapshotPayload,
        String snapshotHash,
        PolicyDecisionType policyDecision,
        int policyVersion,
        ApprovalStatus status,
        UUID reviewerUserId,
        String reviewerUsername,
        String reviewComment,
        Instant reviewedAt,
        Instant expiresAt,
        ExecutionStatus executionStatus,
        String executionResultJson,
        String executionErrorMessage,
        Instant createdAt,
        Instant updatedAt
) {
    public static ApprovalResponse from(
            ApprovalRequest a,
            String requestingUsername,
            String reviewerUsername,
            ToolExecution execution
    ) {
        return new ApprovalResponse(
                a.getId(),
                a.getTenantId(),
                a.getExecutionId(),
                a.getRequestingUserId(),
                requestingUsername,
                a.getToolId(),
                a.getToolName(),
                a.getActionDescription(),
                a.getRiskLevel(),
                a.getProposedArgumentsJson(),
                a.getSnapshotPayload(),
                a.getSnapshotHash(),
                a.getPolicyDecision(),
                a.getPolicyVersion(),
                a.getStatus(),
                a.getReviewerUserId(),
                reviewerUsername,
                a.getReviewComment(),
                a.getReviewedAt(),
                a.getExpiresAt(),
                execution != null ? execution.getStatus() : null,
                execution != null ? execution.getResultJson() : null,
                execution != null ? execution.getErrorMessage() : null,
                a.getCreatedAt(),
                a.getUpdatedAt()
        );
    }
}
