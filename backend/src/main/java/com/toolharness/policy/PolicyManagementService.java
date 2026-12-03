package com.toolharness.policy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.audit.AuditEventType;
import com.toolharness.audit.AuditService;
import com.toolharness.exception.ToolHarnessException;
import com.toolharness.policy.dto.CreatePolicyRequest;
import com.toolharness.policy.dto.PolicyResponse;
import com.toolharness.policy.dto.UpdatePolicyRequest;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.tool.RiskLevel;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PolicyManagementService {

    private final PolicyRepository policyRepository;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public PolicyManagementService(
            PolicyRepository policyRepository,
            AuditService auditService,
            ObjectMapper objectMapper
    ) {
        this.policyRepository = policyRepository;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<PolicyResponse> listPolicies(UUID tenantId) {
        return policyRepository.findByTenantIdOrderByPriorityAscNameAsc(tenantId)
                .stream()
                .map(PolicyResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PolicyResponse getPolicy(UUID tenantId, UUID policyId) {
        Policy policy = findOwnedPolicy(tenantId, policyId);
        return PolicyResponse.from(policy);
    }

    @Transactional
    public PolicyResponse createPolicy(AuthenticatedUser actor, CreatePolicyRequest request) {
        if (policyRepository.findByTenantIdAndName(actor.tenantId(), request.name().trim()).isPresent()) {
            throw new ToolHarnessException(HttpStatus.CONFLICT, "POLICY_EXISTS",
                    "A policy named '" + request.name() + "' already exists for this tenant");
        }
        validatePolicyConfig(request.ruleType(), request.configJson());

        Policy policy = new Policy();
        policy.setTenantId(actor.tenantId());
        policy.setName(request.name().trim());
        policy.setDescription(request.description().trim());
        policy.setEnabled(request.enabled());
        policy.setPriority(request.priority());
        policy.setRuleType(request.ruleType());
        policy.setApplicableToolName(blankToNull(request.applicableToolName()));
        policy.setApplicableRole(request.applicableRole());
        policy.setRiskLevel(request.riskLevel());
        policy.setConfigJson(request.configJson().trim());
        policy.setVersion(1);

        Policy saved = policyRepository.save(policy);
        auditService.record(
                actor.tenantId(), actor.userId(), actor.email(),
                AuditEventType.POLICY_CREATED,
                null, null, null, saved.getApplicableToolName(), null,
                "Created policy '" + saved.getName() + "' (" + saved.getRuleType() + ")",
                Map.of("policyId", saved.getId().toString(), "version", saved.getVersion())
        );
        return PolicyResponse.from(saved);
    }

    @Transactional
    public PolicyResponse updatePolicy(AuthenticatedUser actor, UUID policyId, UpdatePolicyRequest request) {
        Policy policy = findOwnedPolicy(actor.tenantId(), policyId);
        validatePolicyConfig(policy.getRuleType(), request.configJson());

        policy.setDescription(request.description().trim());
        policy.setPriority(request.priority());
        policy.setApplicableToolName(blankToNull(request.applicableToolName()));
        policy.setApplicableRole(request.applicableRole());
        policy.setRiskLevel(request.riskLevel());
        policy.setConfigJson(request.configJson().trim());
        policy.setVersion(policy.getVersion() + 1);

        Policy saved = policyRepository.save(policy);
        auditService.record(
                actor.tenantId(), actor.userId(), actor.email(),
                AuditEventType.POLICY_UPDATED,
                null, null, null, saved.getApplicableToolName(), null,
                "Updated policy '" + saved.getName() + "' to version " + saved.getVersion(),
                Map.of("policyId", saved.getId().toString(), "version", saved.getVersion())
        );
        return PolicyResponse.from(saved);
    }

    @Transactional
    public PolicyResponse updatePolicyStatus(AuthenticatedUser actor, UUID policyId, boolean enabled) {
        Policy policy = findOwnedPolicy(actor.tenantId(), policyId);
        policy.setEnabled(enabled);
        policy.setVersion(policy.getVersion() + 1);

        Policy saved = policyRepository.save(policy);
        auditService.record(
                actor.tenantId(), actor.userId(), actor.email(),
                AuditEventType.POLICY_STATUS_CHANGED,
                null, null, null, saved.getApplicableToolName(), null,
                "Policy '" + saved.getName() + "' " + (enabled ? "enabled" : "disabled") + " (v" + saved.getVersion() + ")",
                Map.of("policyId", saved.getId().toString(), "enabled", enabled, "version", saved.getVersion())
        );
        return PolicyResponse.from(saved);
    }

    private Policy findOwnedPolicy(UUID tenantId, UUID policyId) {
        return policyRepository.findByIdAndTenantId(policyId, tenantId)
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "POLICY_NOT_FOUND", "Policy not found"));
    }

    private void validatePolicyConfig(PolicyRuleType ruleType, String rawConfigJson) {
        JsonNode cfg;
        try {
            cfg = objectMapper.readTree(rawConfigJson);
        } catch (Exception ex) {
            throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                    "Policy configJson must be valid JSON");
        }
        if (cfg == null || !cfg.isObject()) {
            throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                    "Policy configJson must be a JSON object");
        }

        switch (ruleType) {
            case ROLE_ALLOWED -> {
                if (!cfg.has("allowedRoles") || !cfg.get("allowedRoles").isArray() || cfg.get("allowedRoles").isEmpty()) {
                    throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                            "ROLE_ALLOWED requires non-empty 'allowedRoles' array");
                }
            }
            case MAX_AMOUNT -> {
                if (cfg.hasNonNull("maxAmount") && (!cfg.get("maxAmount").isNumber() || cfg.get("maxAmount").decimalValue().signum() <= 0)) {
                    throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                            "MAX_AMOUNT 'maxAmount' must be a positive number");
                }
                if (cfg.hasNonNull("requireApprovalAbove") && (!cfg.get("requireApprovalAbove").isNumber() || cfg.get("requireApprovalAbove").decimalValue().signum() < 0)) {
                    throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                            "MAX_AMOUNT 'requireApprovalAbove' must be non-negative");
                }
            }
            case RISK_THRESHOLD -> {
                validateOptionalRiskField(cfg, "maxAutoApproveRisk");
                validateOptionalRiskField(cfg, "denyAtOrAboveRisk");
            }
            case APPROVAL_REQUIRED -> {
                if (cfg.has("requireApproval") && !cfg.get("requireApproval").isBoolean()) {
                    throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                            "APPROVAL_REQUIRED 'requireApproval' must be boolean");
                }
            }
            case TOOL_ENABLED -> {
                if (!cfg.has("enabled") || !cfg.get("enabled").isBoolean()) {
                    throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                            "TOOL_ENABLED requires boolean 'enabled'");
                }
            }
            case TOOL_PROHIBITED -> {
                if (cfg.has("prohibited") && !cfg.get("prohibited").isBoolean()) {
                    throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                            "TOOL_PROHIBITED 'prohibited' must be boolean");
                }
            }
        }
    }

    private void validateOptionalRiskField(JsonNode cfg, String field) {
        if (cfg.hasNonNull(field) && !cfg.get(field).asText().isBlank()) {
            try {
                RiskLevel.valueOf(cfg.get(field).asText().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_POLICY_CONFIG",
                        "Invalid RiskLevel for '" + field + "'");
            }
        }
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
