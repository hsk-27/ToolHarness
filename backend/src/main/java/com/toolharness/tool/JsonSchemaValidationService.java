package com.toolharness.tool;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class JsonSchemaValidationService {

    private final ObjectMapper objectMapper;
    private final ObjectMapper canonicalMapper;
    private final JsonSchemaFactory schemaFactory;
    private final SchemaValidatorsConfig validatorsConfig;

    public JsonSchemaValidationService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.canonicalMapper = objectMapper.copy()
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
        this.schemaFactory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V7);
        this.validatorsConfig = SchemaValidatorsConfig.builder()
                .typeLoose(false)
                .build();
    }

    public ValidationResult validate(String rawSchemaJson, String rawArgumentsJson) {
        if (rawArgumentsJson == null || rawArgumentsJson.isBlank()) {
            return ValidationResult.failure(List.of("Tool arguments must not be empty"));
        }

        JsonNode argumentsNode;
        try {
            argumentsNode = objectMapper.readTree(rawArgumentsJson);
        } catch (JsonProcessingException ex) {
            return ValidationResult.failure(List.of("Malformed JSON arguments: " + ex.getOriginalMessage()));
        }

        if (argumentsNode == null || argumentsNode.isNull() || !argumentsNode.isObject()) {
            return ValidationResult.failure(List.of("Tool arguments must be a JSON object"));
        }

        JsonNode schemaNode;
        try {
            schemaNode = objectMapper.readTree(rawSchemaJson);
        } catch (JsonProcessingException ex) {
            return ValidationResult.failure(List.of("Registered tool schema is invalid JSON"));
        }

        JsonSchema schema = schemaFactory.getSchema(schemaNode, validatorsConfig);
        Set<ValidationMessage> messages = schema.validate(argumentsNode);
        if (!messages.isEmpty()) {
            List<String> errors = messages.stream()
                    .map(ValidationMessage::getMessage)
                    .sorted()
                    .toList();
            return ValidationResult.failure(errors);
        }

        try {
            String canonical = canonicalMapper.writeValueAsString(
                    canonicalMapper.treeToValue(argumentsNode, Object.class)
            );
            return ValidationResult.success(argumentsNode, canonical);
        } catch (JsonProcessingException ex) {
            return ValidationResult.failure(List.of("Failed to canonicalize validated arguments"));
        }
    }

    public boolean isValidSchemaDefinition(String rawSchemaJson) {
        if (rawSchemaJson == null || rawSchemaJson.isBlank()) {
            return false;
        }
        try {
            JsonNode schemaNode = objectMapper.readTree(rawSchemaJson);
            if (!schemaNode.isObject()) {
                return false;
            }
            schemaFactory.getSchema(schemaNode, validatorsConfig);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    public record ValidationResult(
            boolean valid,
            JsonNode parsedArguments,
            String canonicalJson,
            List<String> errors
    ) {
        public static ValidationResult success(JsonNode parsedArguments, String canonicalJson) {
            return new ValidationResult(true, parsedArguments, canonicalJson, List.of());
        }

        public static ValidationResult failure(List<String> errors) {
            return new ValidationResult(false, null, null, errors);
        }

        public String errorSummary() {
            return String.join("; ", errors);
        }
    }
}
