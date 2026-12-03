package com.toolharness.policy.dto;

import com.toolharness.policy.PolicyRuleType;
import com.toolharness.tool.RiskLevel;
import com.toolharness.user.Role;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreatePolicyRequest(
        @NotBlank @Size(max = 128) String name,
        @NotBlank @Size(max = 1000) String description,
        boolean enabled,
        @Min(1) @Max(10000) int priority,
        @NotNull PolicyRuleType ruleType,
        String applicableToolName,
        Role applicableRole,
        RiskLevel riskLevel,
        @NotBlank String configJson
) {
}
