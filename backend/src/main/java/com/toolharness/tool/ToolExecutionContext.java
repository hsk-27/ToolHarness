package com.toolharness.tool;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

public record ToolExecutionContext(
        UUID tenantId,
        UUID executionId,
        UUID requestingUserId,
        UUID approverUserId,
        ToolDefinition toolDefinition,
        JsonNode validatedArguments
) {
}
