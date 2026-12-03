package com.toolharness.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password", "passwordhash", "secret", "jwtsecret", "apikey",
            "api_key", "token", "authorization", "credential", "privatekey"
    );

    private final AuditEventRepository repository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public AuditEvent record(
            UUID tenantId,
            UUID actorUserId,
            String actorUsername,
            AuditEventType eventType,
            UUID executionId,
            UUID approvalId,
            UUID toolId,
            String toolName,
            String decision,
            String description,
            Map<String, Object> metadata
    ) {
        AuditEvent event = new AuditEvent();
        event.setTenantId(tenantId);
        event.setActorUserId(actorUserId);
        event.setActorUsername(actorUsername);
        event.setEventType(eventType);
        event.setExecutionId(executionId);
        event.setApprovalId(approvalId);
        event.setToolId(toolId);
        event.setToolName(toolName);
        event.setDecision(decision);
        event.setDescription(description);
        event.setMetadataJson(serializeSafeMetadata(metadata));
        return repository.save(event);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AuditEvent recordInNewTransaction(
            UUID tenantId,
            UUID actorUserId,
            String actorUsername,
            AuditEventType eventType,
            UUID executionId,
            UUID approvalId,
            UUID toolId,
            String toolName,
            String decision,
            String description,
            Map<String, Object> metadata
    ) {
        return record(
                tenantId,
                actorUserId,
                actorUsername,
                eventType,
                executionId,
                approvalId,
                toolId,
                toolName,
                decision,
                description,
                metadata
        );
    }

    @Transactional(readOnly = true)
    public Page<AuditEventResponse> search(
            UUID tenantId,
            String actor,
            AuditEventType eventType,
            String toolName,
            UUID executionId,
            String decision,
            Instant from,
            Instant to,
            Pageable pageable
    ) {
        Specification<AuditEvent> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenantId"), tenantId));

            if (actor != null && !actor.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("actorUsername")), "%" + actor.trim().toLowerCase(Locale.ROOT) + "%"));
            }
            if (eventType != null) {
                predicates.add(cb.equal(root.get("eventType"), eventType));
            }
            if (toolName != null && !toolName.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("toolName")), toolName.trim().toLowerCase(Locale.ROOT)));
            }
            if (executionId != null) {
                predicates.add(cb.equal(root.get("executionId"), executionId));
            }
            if (decision != null && !decision.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("decision")), decision.trim().toUpperCase(Locale.ROOT)));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        return repository.findAll(spec, pageable).map(AuditEventResponse::from);
    }

    @Transactional(readOnly = true)
    public List<AuditEventResponse> findByExecution(UUID tenantId, UUID executionId) {
        return repository.findByTenantIdAndExecutionIdOrderByCreatedAtAsc(tenantId, executionId)
                .stream()
                .map(AuditEventResponse::from)
                .toList();
    }

    private String serializeSafeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        Map<String, Object> sanitized = sanitizeMap(metadata);
        try {
            return objectMapper.writeValueAsString(sanitized);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize audit metadata", e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sanitizeMap(Map<String, Object> input) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            String key = entry.getKey();
            String normalized = key == null ? "" : key.toLowerCase(Locale.ROOT).replace("-", "");
            if (SENSITIVE_KEYS.contains(normalized)) {
                result.put(key, "[REDACTED]");
            } else if (entry.getValue() instanceof Map<?, ?> nested) {
                result.put(key, sanitizeMap((Map<String, Object>) nested));
            } else {
                result.put(key, entry.getValue());
            }
        }
        return result;
    }
}
