package com.toolharness.tool.dto;

import com.toolharness.tool.OperationType;
import com.toolharness.tool.RiskLevel;
import com.toolharness.tool.ToolCategory;
import com.toolharness.tool.ToolDefinition;
import java.time.Instant;
import java.util.UUID;

public record ToolDefinitionResponse(
        UUID id,
        UUID tenantId,
        String name,
        String displayName,
        String description,
        ToolCategory category,
        OperationType operationType,
        RiskLevel riskLevel,
        String inputSchema,
        boolean requiresApproval,
        boolean enabled,
        boolean executable,
        String executorKey,
        String constraintsJson,
        Instant createdAt,
        Instant updatedAt
) {
    public static ToolDefinitionResponse from(ToolDefinition tool, boolean hasTrustedExecutor) {
        return new ToolDefinitionResponse(
                tool.getId(),
                tool.getTenantId(),
                tool.getName(),
                tool.getDisplayName(),
                tool.getDescription(),
                tool.getCategory(),
                tool.getOperationType(),
                tool.getRiskLevel(),
                tool.getInputSchema(),
                tool.isRequiresApproval(),
                tool.isEnabled(),
                hasTrustedExecutor,
                tool.getExecutorKey(),
                tool.getConstraintsJson(),
                tool.getCreatedAt(),
                tool.getUpdatedAt()
        );
    }
}
