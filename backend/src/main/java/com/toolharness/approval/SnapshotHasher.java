package com.toolharness.approval;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Builds canonical immutable action snapshots and computes SHA-256 digests
 * so human approvals bind cryptographically to the exact proposed tool call.
 */
@Component
public class SnapshotHasher {

    private final ObjectMapper canonicalMapper;

    public SnapshotHasher(ObjectMapper objectMapper) {
        this.canonicalMapper = objectMapper.copy()
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    public String buildSnapshotPayload(
            UUID executionId,
            UUID tenantId,
            UUID requestingUserId,
            UUID toolId,
            String toolName,
            String canonicalArgumentsJson,
            int policyVersion
    ) {
        try {
            Object parsedArgs = canonicalMapper.readValue(canonicalArgumentsJson, Object.class);
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("executionId", executionId.toString());
            snapshot.put("policyVersion", policyVersion);
            snapshot.put("requestingUserId", requestingUserId.toString());
            snapshot.put("tenantId", tenantId.toString());
            snapshot.put("toolId", toolId.toString());
            snapshot.put("toolName", toolName);
            snapshot.put("validatedArguments", parsedArgs);
            return canonicalMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize canonical action snapshot", ex);
        }
    }

    public String sha256(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public boolean matches(String expectedHash, String actualPayload) {
        String actualHash = sha256(actualPayload);
        return MessageDigest.isEqual(
                expectedHash.getBytes(StandardCharsets.UTF_8),
                actualHash.getBytes(StandardCharsets.UTF_8)
        );
    }
}
