package com.toolharness.policy.dto;

import com.toolharness.policy.Policy;
import com.toolharness.policy.PolicyRuleType;
import com.toolharness.tool.RiskLevel;
import com.toolharness.user.Role;
import java.time.Instant;
import java.util.UUID;

public record PolicyResponse(
        UUID id,
        UUID tenantId,
        String name,
        String description,
        boolean enabled,
        int priority,
        PolicyRuleType ruleType,
        String applicableToolName,
        Role applicableRole,
        RiskLevel riskLevel,
        String configJson,
        int version,
        Instant createdAt,
        Instant updatedAt
) {
    public static PolicyResponse from(Policy p) {
        return new PolicyResponse(
                p.getId(),
                p.getTenantId(),
                p.getName(),
                p.getDescription(),
                p.isEnabled(),
                p.getPriority(),
                p.getRuleType(),
                p.getApplicableToolName(),
                p.getApplicableRole(),
                p.getRiskLevel(),
                p.getConfigJson(),
                p.getVersion(),
                p.getCreatedAt(),
                p.getUpdatedAt()
        );
    }
}
