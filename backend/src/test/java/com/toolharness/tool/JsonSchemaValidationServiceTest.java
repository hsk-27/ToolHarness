package com.toolharness.tool;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JsonSchemaValidationServiceTest {

    private static final String REFUND_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "orderId": { "type": "string", "minLength": 3, "maxLength": 64 },
                "amount": { "type": "number", "exclusiveMinimum": 0, "maximum": 10000 },
                "reason": { "type": "string", "minLength": 3, "maxLength": 500 },
                "channel": { "type": "string", "enum": ["ORIGINAL", "CREDIT"] }
              },
              "required": ["orderId", "amount", "reason"],
              "additionalProperties": false
            }""";

    private JsonSchemaValidationService service;

    @BeforeEach
    void setUp() {
        service = new JsonSchemaValidationService(new ObjectMapper());
    }

    @Test
    void acceptsValidArgumentsAndCanonicalizesKeys() {
        var result = service.validate(REFUND_SCHEMA, "{\"reason\":\"Defective item\",\"orderId\":\"ORD-1001\",\"amount\":150.5}");
        assertThat(result.valid()).isTrue();
        assertThat(result.canonicalJson()).isEqualTo("{\"amount\":150.5,\"orderId\":\"ORD-1001\",\"reason\":\"Defective item\"}");
    }

    @Test
    void rejectsMissingRequiredField() {
        var result = service.validate(REFUND_SCHEMA, "{\"orderId\":\"ORD-1001\",\"amount\":100}");
        assertThat(result.valid()).isFalse();
        assertThat(result.errorSummary()).contains("reason");
    }

    @Test
    void rejectsIncorrectArgumentType() {
        var result = service.validate(REFUND_SCHEMA, "{\"orderId\":\"ORD-1001\",\"amount\":\"five-hundred\",\"reason\":\"Broken\"}");
        assertThat(result.valid()).isFalse();
        assertThat(result.errorSummary()).contains("amount");
    }

    @Test
    void rejectsUnexpectedAdditionalFields() {
        var result = service.validate(REFUND_SCHEMA, "{\"orderId\":\"ORD-1001\",\"amount\":50,\"reason\":\"Broken\",\"adminOverride\":true}");
        assertThat(result.valid()).isFalse();
        assertThat(result.errorSummary()).contains("adminOverride");
    }

    @Test
    void rejectsInvalidNumericRange() {
        var result = service.validate(REFUND_SCHEMA, "{\"orderId\":\"ORD-1001\",\"amount\":0,\"reason\":\"Broken\"}");
        assertThat(result.valid()).isFalse();
        assertThat(result.errorSummary()).contains("amount");
    }

    @Test
    void rejectsInvalidEnumAndStringLength() {
        var result = service.validate(REFUND_SCHEMA, "{\"orderId\":\"O\",\"amount\":10,\"reason\":\"Broken\",\"channel\":\"CASH\"}");
        assertThat(result.valid()).isFalse();
        assertThat(result.errors()).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void rejectsMalformedJsonAndNullValues() {
        assertThat(service.validate(REFUND_SCHEMA, "{bad json").valid()).isFalse();
        assertThat(service.validate(REFUND_SCHEMA, "null").valid()).isFalse();
        assertThat(service.validate(REFUND_SCHEMA, "{\"orderId\":null,\"amount\":10,\"reason\":\"Broken\"}").valid()).isFalse();
    }
}
