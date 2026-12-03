package com.toolharness.tool.dto;

import com.toolharness.tool.OperationType;
import com.toolharness.tool.RiskLevel;
import com.toolharness.tool.ToolCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateToolRequest(
        @NotBlank
        @Pattern(regexp = "^[a-z][a-z0-9_]{2,60}$", message = "Tool name must be lowercase snake_case (3-61 chars)")
        String name,

        @NotBlank
        @Size(max = 128)
        String displayName,

        @NotBlank
        @Size(max = 1000)
        String description,

        @NotNull
        ToolCategory category,

        @NotNull
        OperationType operationType,

        @NotNull
        RiskLevel riskLevel,

        @NotBlank
        String inputSchema,

        boolean requiresApproval,
        boolean enabled,
        String executorKey,
        String constraintsJson
) {
}
