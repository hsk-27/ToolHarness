package com.toolharness.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.config.ToolHarnessProperties;
import com.toolharness.exception.ToolHarnessException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Real OpenAI-compatible Chat Completions adapter isolated behind configuration.
 * Never logs API keys or passes internal credentials to the model.
 */
public class OpenAICompatibleAIProvider implements AIProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAICompatibleAIProvider.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;

    public OpenAICompatibleAIProvider(ToolHarnessProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.model = properties.ai().model();

        int timeoutMs = Math.max(properties.ai().timeoutMs(), 2000);
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(timeoutMs));

        String baseUrl = properties.ai().baseUrl();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.ai().apiKey())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    public String providerName() {
        return "openai-compatible:" + model;
    }

    @Override
    public AIProviderResponse generateResponse(AIProviderRequest request) {
        try {
            Map<String, Object> payload = buildRequestPayload(request);
            String rawResponse = restClient.post()
                    .uri("/chat/completions")
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            return parseResponse(rawResponse);
        } catch (RestClientResponseException ex) {
            log.warn("AI provider HTTP error: status={}", ex.getStatusCode().value());
            if (ex.getStatusCode().value() == 429) {
                throw new ToolHarnessException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "AI_PROVIDER_RATE_LIMITED",
                        "AI provider rate limit exceeded. Please retry shortly."
                );
            }
            throw new ToolHarnessException(
                    HttpStatus.BAD_GATEWAY,
                    "AI_PROVIDER_ERROR",
                    "AI provider returned an upstream error (HTTP " + ex.getStatusCode().value() + ")."
            );
        } catch (RestClientException ex) {
            log.warn("AI provider communication failure: {}", ex.getMessage());
            throw new ToolHarnessException(
                    HttpStatus.GATEWAY_TIMEOUT,
                    "AI_PROVIDER_UNAVAILABLE",
                    "AI provider request timed out or could not be reached."
            );
        } catch (ToolHarnessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Failed to parse AI provider response", ex);
            throw new ToolHarnessException(
                    HttpStatus.BAD_GATEWAY,
                    "AI_PROVIDER_MALFORMED_RESPONSE",
                    "AI provider returned an unreadable response."
            );
        }
    }

    private Map<String, Object> buildRequestPayload(AIProviderRequest request) throws Exception {
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of(
                "role", "system",
                "content", "You are ToolHarness Assistant. You may propose registered tool calls with JSON arguments matching their schemas. "
                        + "You never execute tools directly and never bypass backend policy enforcement."
        ));

        for (AIChatMessage m : request.messages()) {
            String role = switch (m.role().toLowerCase()) {
                case "assistant" -> "assistant";
                case "system" -> "system";
                default -> "user";
            };
            messages.add(Map.of("role", role, "content", m.content()));
        }

        List<Map<String, Object>> tools = new ArrayList<>();
        for (AIToolDescriptor tool : request.availableTools()) {
            JsonNode schemaNode = objectMapper.readTree(tool.inputSchemaJson());
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", tool.name());
            function.put("description", tool.description());
            function.put("parameters", schemaNode);

            Map<String, Object> wrapper = new LinkedHashMap<>();
            wrapper.put("type", "function");
            wrapper.put("function", function);
            tools.add(wrapper);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        if (!tools.isEmpty()) {
            body.put("tools", tools);
            body.put("tool_choice", "auto");
        }
        return body;
    }

    private AIProviderResponse parseResponse(String rawResponse) throws Exception {
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new ToolHarnessException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_EMPTY", "AI provider returned an empty body.");
        }
        JsonNode root = objectMapper.readTree(rawResponse);
        JsonNode message = root.path("choices").path(0).path("message");
        if (message.isMissingNode()) {
            throw new ToolHarnessException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_MALFORMED", "AI response missing choices[0].message.");
        }

        String text = message.path("content").isTextual() ? message.path("content").asText() : "";
        List<ProposedToolCall> calls = new ArrayList<>();
        JsonNode toolCalls = message.path("tool_calls");
        if (toolCalls.isArray()) {
            for (JsonNode tc : toolCalls) {
                String callId = tc.path("id").asText("call-" + UUID.randomUUID());
                JsonNode fn = tc.path("function");
                String name = fn.path("name").asText("");
                String rawArgs = fn.path("arguments").isTextual()
                        ? fn.path("arguments").asText()
                        : objectMapper.writeValueAsString(fn.path("arguments"));
                if (!name.isBlank()) {
                    calls.add(new ProposedToolCall(callId, name, rawArgs));
                }
            }
        }
        return new AIProviderResponse(text, calls);
    }
}
