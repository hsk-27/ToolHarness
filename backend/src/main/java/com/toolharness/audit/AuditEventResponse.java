package com.toolharness.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditEventResponse(
        UUID id,
        UUID tenantId,
        UUID actorUserId,
        String actorUsername,
        AuditEventType eventType,
        UUID executionId,
        UUID approvalId,
        UUID toolId,
        String toolName,
        String decision,
        String description,
        String metadataJson,
        Instant createdAt
) {
    public static AuditEventResponse from(AuditEvent e) {
        return new AuditEventResponse(
                e.getId(),
                e.getTenantId(),
                e.getActorUserId(),
                e.getActorUsername(),
                e.getEventType(),
                e.getExecutionId(),
                e.getApprovalId(),
                e.getToolId(),
                e.getToolName(),
                e.getDecision(),
                e.getDescription(),
                e.getMetadataJson(),
                e.getCreatedAt()
        );
    }
}
