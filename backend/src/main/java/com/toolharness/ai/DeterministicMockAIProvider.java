package com.toolharness.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic local AI provider used when no external API key is configured
 * and during automated tests. Never bypasses backend validation or policy checks.
 */
public class DeterministicMockAIProvider implements AIProvider {

    private static final Pattern ORDER_PATTERN = Pattern.compile("\\b(ORD-\\d+)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_PATTERN = Pattern.compile("\\$?(\\d+(?:\\.\\d{1,2})?)");

    private final ObjectMapper objectMapper;

    public DeterministicMockAIProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public String providerName() {
        return "deterministic-mock";
    }

    @Override
    public AIProviderResponse generateResponse(AIProviderRequest request) {
        List<AIChatMessage> messages = request.messages();
        if (messages == null || messages.isEmpty()) {
            return new AIProviderResponse("Please provide a request so I can assist you.", List.of());
        }

        AIChatMessage last = messages.get(messages.size() - 1);
        if ("tool".equalsIgnoreCase(last.role())) {
            return new AIProviderResponse(summarizeToolOutcomes(last.content()), List.of());
        }

        String prompt = last.content() != null ? last.content().trim() : "";
        String lower = prompt.toLowerCase(Locale.ROOT);

        // 1. Prohibited operation demo: delete customer
        if ((lower.contains("delete") || lower.contains("remove") || lower.contains("purge"))
                && lower.contains("customer")) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("customerId", "CUST-1001");
            args.put("reason", prompt);
            return proposeSingle("delete_customer", args,
                    "Proposing `delete_customer` for backend policy evaluation.");
        }

        // 2. Financial operation demo: request_refund
        if (lower.contains("refund")) {
            String orderId = extractOrderId(prompt, "ORD-1001");
            BigDecimal amount = extractRefundAmount(prompt, orderId);
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("orderId", orderId);
            args.put("amount", amount);
            args.put("reason", prompt.length() > 8 ? prompt : "Customer requested refund");
            return proposeSingle("request_refund", args,
                    "Proposing `request_refund` for order " + orderId + " (amount " + amount + ").");
        }

        // 3. Write operation demo: create_support_ticket
        if (lower.contains("ticket") || lower.contains("support") || lower.contains("escalate") || lower.contains("issue")) {
            String priority = "MEDIUM";
            if (lower.contains("urgent") || lower.contains("critical")) {
                priority = "HIGH";
            } else if (lower.contains("high")) {
                priority = "HIGH";
            } else if (lower.contains("low")) {
                priority = "LOW";
            }
            String title = prompt.length() > 80 ? prompt.substring(0, 77) + "..." : prompt;
            if (title.length() < 5) {
                title = "Customer Support Request";
            }
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("title", title);
            args.put("description", prompt);
            args.put("priority", priority);
            return proposeSingle("create_support_ticket", args,
                    "Proposing `create_support_ticket` with priority " + priority + ".");
        }

        // 4. Read operation demo: lookup_order
        if (lower.contains("order") || lower.contains("lookup") || lower.contains("look up") || ORDER_PATTERN.matcher(prompt).find()) {
            String orderId = extractOrderId(prompt, "ORD-1001");
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("orderId", orderId);
            return proposeSingle("lookup_order", args,
                    "Proposing `lookup_order` for order " + orderId + ".");
        }

        // 5. General guidance
        List<String> toolNames = request.availableTools().stream()
                .map(AIToolDescriptor::name)
                .toList();
        return new AIProviderResponse(
                "I am running with the deterministic local provider. Available registered tools for your tenant: "
                        + String.join(", ", toolNames)
                        + ". Try asking me to look up order ORD-1001, create a support ticket, request a refund for ORD-1001 for 250, or delete a customer record.",
                List.of()
        );
    }

    private AIProviderResponse proposeSingle(String toolName, Map<String, Object> args, String text) {
        try {
            String json = objectMapper.writeValueAsString(args);
            ProposedToolCall call = new ProposedToolCall("mock-call-" + UUID.randomUUID(), toolName, json);
            return new AIProviderResponse(text, List.of(call));
        } catch (JsonProcessingException e) {
            return new AIProviderResponse("Failed to serialize proposed arguments.", List.of());
        }
    }

    private String extractOrderId(String prompt, String fallback) {
        Matcher m = ORDER_PATTERN.matcher(prompt);
        if (m.find()) {
            return m.group(1).toUpperCase(Locale.ROOT);
        }
        return fallback;
    }

    private BigDecimal extractRefundAmount(String prompt, String orderId) {
        String withoutOrder = prompt.replace(orderId, " ").replace(orderId.toLowerCase(Locale.ROOT), " ");
        Matcher m = AMOUNT_PATTERN.matcher(withoutOrder);
        List<BigDecimal> numbers = new ArrayList<>();
        while (m.find()) {
            try {
                numbers.add(new BigDecimal(m.group(1)));
            } catch (NumberFormatException ignored) {
            }
        }
        if (!numbers.isEmpty()) {
            return numbers.get(numbers.size() - 1);
        }
        return new BigDecimal("100.00");
    }

    private String summarizeToolOutcomes(String toolSummary) {
        if (toolSummary == null || toolSummary.isBlank()) {
            return "Action processing completed.";
        }
        return toolSummary;
    }
}
