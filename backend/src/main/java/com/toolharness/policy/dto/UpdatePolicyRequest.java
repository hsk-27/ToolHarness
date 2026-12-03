package com.toolharness.policy.dto;

import com.toolharness.tool.RiskLevel;
import com.toolharness.user.Role;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdatePolicyRequest(
        @NotBlank @Size(max = 1000) String description,
        @Min(1) @Max(10000) int priority,
        String applicableToolName,
        Role applicableRole,
        RiskLevel riskLevel,
        @NotBlank String configJson
) {
}
