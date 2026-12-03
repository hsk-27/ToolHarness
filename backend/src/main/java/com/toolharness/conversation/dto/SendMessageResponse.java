package com.toolharness.conversation.dto;

import com.toolharness.execution.dto.ExecutionResponse;
import java.util.List;

public record SendMessageResponse(
        ConversationResponse.MessageItem userMessage,
        ConversationResponse.MessageItem assistantMessage,
        List<ExecutionResponse> executions,
        String providerName
) {
}
