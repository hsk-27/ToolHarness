package com.toolharness.ai;

import java.util.List;

public interface AIProvider {

    String providerName();

    AIProviderResponse generateResponse(AIProviderRequest request);

    record AIProviderRequest(
            List<AIChatMessage> messages,
            List<AIToolDescriptor> availableTools
    ) {}

    record AIChatMessage(
            String role,
            String content
    ) {}

    record AIToolDescriptor(
            String name,
            String description,
            String inputSchemaJson
    ) {}

    record ProposedToolCall(
            String callId,
            String toolName,
            String rawArgumentsJson
    ) {}

    record AIProviderResponse(
            String assistantText,
            List<ProposedToolCall> proposedToolCalls
    ) {}
}
