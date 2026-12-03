package com.toolharness.tool.dto;

import com.toolharness.tool.RiskLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateToolRequest(
        @NotBlank
        @Size(max = 128)
        String displayName,

        @NotBlank
        @Size(max = 1000)
        String description,

        @NotNull
        RiskLevel riskLevel,

        @NotBlank
        String inputSchema,

        boolean requiresApproval,
        String constraintsJson
) {
}
