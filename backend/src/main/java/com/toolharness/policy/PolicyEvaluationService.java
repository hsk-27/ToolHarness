package com.toolharness.policy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.domain.DemonstrationOrder;
import com.toolharness.domain.DemonstrationOrderRepository;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.tool.RiskLevel;
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolExecutorRegistry;
import com.toolharness.user.Role;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Deterministic policy evaluation service.
 *
 * Precedence order (conservative: denials always override approvals/allows):
 * 1. Tenant / active user validation
 * 2. Tool availability (enabled) and trusted backend executor check
 * 3. Input validation presence check
 * 4. Explicit deny rules (TOOL_PROHIBITED, TOOL_ENABLED=false, RISK_THRESHOLD denyAtOrAboveRisk, CRITICAL risk)
 * 5. User role permission checks (VIEWER read-only, ROLE_ALLOWED rules, APPROVER initiation block)
 * 6. Tool-specific constraints (MAX_AMOUNT limit and order-total validation for request_refund)
 * 7. Approval requirements (tool.requiresApproval, APPROVAL_REQUIRED, RISK_THRESHOLD maxAutoApproveRisk, MAX_AMOUNT requireApprovalAbove)
 * 8. Final ALLOW decision
 */
@Service
public class PolicyEvaluationService {

    private final PolicyRepository policyRepository;
    private final ToolExecutorRegistry executorRegistry;
    private final DemonstrationOrderRepository orderRepository;
    private final ObjectMapper objectMapper;

    public PolicyEvaluationService(
            PolicyRepository policyRepository,
            ToolExecutorRegistry executorRegistry,
            DemonstrationOrderRepository orderRepository,
            ObjectMapper objectMapper
    ) {
        this.policyRepository = policyRepository;
        this.executorRegistry = executorRegistry;
        this.orderRepository = orderRepository;
        this.objectMapper = objectMapper;
    }

    public int computeEffectivePolicyVersion(UUID tenantId, String toolName) {
        List<Policy> applicable = findApplicablePolicies(tenantId, toolName);
        return calculateVersionHash(applicable);
    }

    public PolicyEvaluationResult evaluate(
            AuthenticatedUser user,
            ToolDefinition tool,
            JsonNode validatedArguments
    ) {
        List<Policy> applicable = findApplicablePolicies(user.tenantId(), tool.getName());
        int effectiveVersion = calculateVersionHash(applicable);

        // 1. Tenant & active status validation
        if (!user.active() || !user.tenantId().equals(tool.getTenantId())) {
            return new PolicyEvaluationResult(
                    PolicyDecisionType.DENY,
                    "Tenant mismatch or inactive actor prevents action execution.",
                    null,
                    effectiveVersion
            );
        }

        // 4a. Check explicit TOOL_PROHIBITED rules before availability so prohibited tools get an explicit policy denial
        for (Policy policy : applicable) {
            if (policy.getRuleType() == PolicyRuleType.TOOL_PROHIBITED && matchesScope(policy, tool, user)) {
                JsonNode cfg = parseConfig(policy.getConfigJson());
                if (cfg.path("prohibited").asBoolean(true)) {
                    return new PolicyEvaluationResult(
                            PolicyDecisionType.DENY,
                            "The requested tool '" + tool.getName() + "' is explicitly prohibited by policy '" + policy.getName() + "'.",
                            policy.getId(),
                            effectiveVersion
                    );
                }
            }
        }

        // 2. Tool availability & trusted executor validation
        if (!tool.isEnabled()) {
            return new PolicyEvaluationResult(
                    PolicyDecisionType.DENY,
                    "Tool '" + tool.getName() + "' is currently disabled for this tenant.",
                    null,
                    effectiveVersion
            );
        }
        if (!executorRegistry.hasExecutor(tool.getExecutorKey())) {
            return new PolicyEvaluationResult(
                    PolicyDecisionType.DENY,
                    "Tool '" + tool.getName() + "' does not have a trusted backend executor implementation.",
                    null,
                    effectiveVersion
            );
        }

        // 3. Validated input check
        if (validatedArguments == null || !validatedArguments.isObject()) {
            return new PolicyEvaluationResult(
                    PolicyDecisionType.DENY,
                    "Validated tool arguments are missing.",
                    null,
                    effectiveVersion
            );
        }

        // 4b. Other explicit deny rules (TOOL_ENABLED=false, RISK_THRESHOLD denyAtOrAboveRisk, CRITICAL risk)
        for (Policy policy : applicable) {
            if (!matchesScope(policy, tool, user)) {
                continue;
            }
            if (policy.getRuleType() == PolicyRuleType.TOOL_ENABLED) {
                JsonNode cfg = parseConfig(policy.getConfigJson());
                if (!cfg.path("enabled").asBoolean(true)) {
                    return new PolicyEvaluationResult(
                            PolicyDecisionType.DENY,
                            "Tool '" + tool.getName() + "' is disabled by policy '" + policy.getName() + "'.",
                            policy.getId(),
                            effectiveVersion
                    );
                }
            }
            if (policy.getRuleType() == PolicyRuleType.RISK_THRESHOLD) {
                JsonNode cfg = parseConfig(policy.getConfigJson());
                String denyAtStr = cfg.path("denyAtOrAboveRisk").asText("");
                if (!denyAtStr.isBlank()) {
                    RiskLevel denyLevel = RiskLevel.valueOf(denyAtStr.toUpperCase());
                    if (tool.getRiskLevel().getSeverity() >= denyLevel.getSeverity()) {
                        return new PolicyEvaluationResult(
                                PolicyDecisionType.DENY,
                                "Tool risk level " + tool.getRiskLevel() + " meets or exceeds denial threshold " + denyLevel + " in policy '" + policy.getName() + "'.",
                                policy.getId(),
                                effectiveVersion
                        );
                    }
                }
            }
        }

        if (tool.getRiskLevel() == RiskLevel.CRITICAL) {
            return new PolicyEvaluationResult(
                    PolicyDecisionType.DENY,
                    "CRITICAL risk operations are denied by default platform controls.",
                    null,
                    effectiveVersion
            );
        }

        // 5. User permission checks
        if (user.role() == Role.VIEWER) {
            return new PolicyEvaluationResult(
                    PolicyDecisionType.DENY,
                    "Users with VIEWER role are read-only and cannot invoke tools.",
                    null,
                    effectiveVersion
            );
        }

        List<Policy> rolePolicies = applicable.stream()
                .filter(p -> p.getRuleType() == PolicyRuleType.ROLE_ALLOWED && matchesToolAndRisk(p, tool))
                .toList();

        if (!rolePolicies.isEmpty()) {
            boolean allowedByRolePolicy = false;
            Policy denyingPolicy = rolePolicies.get(0);
            for (Policy rp : rolePolicies) {
                JsonNode cfg = parseConfig(rp.getConfigJson());
                JsonNode allowedRolesNode = cfg.path("allowedRoles");
                if (allowedRolesNode.isArray()) {
                    for (JsonNode r : allowedRolesNode) {
                        if (user.role().name().equalsIgnoreCase(r.asText())) {
                            allowedByRolePolicy = true;
                            break;
                        }
                    }
                }
                if (allowedByRolePolicy) {
                    break;
                }
            }
            if (!allowedByRolePolicy) {
                return new PolicyEvaluationResult(
                        PolicyDecisionType.DENY,
                        "Role " + user.role() + " is not authorized to invoke tool '" + tool.getName() + "' under policy '" + denyingPolicy.getName() + "'.",
                        denyingPolicy.getId(),
                        effectiveVersion
                );
            }
        } else if (user.role() == Role.APPROVER) {
            return new PolicyEvaluationResult(
                    PolicyDecisionType.DENY,
                    "Users with APPROVER role cannot initiate tool executions unless explicitly authorized.",
                    null,
                    effectiveVersion
            );
        }

        // 6. Tool-specific constraints (MAX_AMOUNT & domain amount validation)
        for (Policy policy : applicable) {
            if (policy.getRuleType() == PolicyRuleType.MAX_AMOUNT && matchesScope(policy, tool, user)) {
                JsonNode cfg = parseConfig(policy.getConfigJson());
                if (validatedArguments.has("amount") && validatedArguments.get("amount").isNumber()) {
                    BigDecimal requestedAmount = validatedArguments.get("amount").decimalValue();
                    if (requestedAmount.compareTo(BigDecimal.ZERO) <= 0) {
                        return new PolicyEvaluationResult(
                                PolicyDecisionType.DENY,
                                "Requested amount must be greater than zero.",
                                policy.getId(),
                                effectiveVersion
                        );
                    }
                    if (cfg.hasNonNull("maxAmount")) {
                        BigDecimal maxAllowed = cfg.get("maxAmount").decimalValue();
                        if (requestedAmount.compareTo(maxAllowed) > 0) {
                            return new PolicyEvaluationResult(
                                    PolicyDecisionType.DENY,
                                    "Requested amount " + requestedAmount + " exceeds configured policy limit of " + maxAllowed + ".",
                                    policy.getId(),
                                    effectiveVersion
                            );
                        }
                    }
                }
            }
        }

        if ("request_refund".equals(tool.getExecutorKey())) {
            String orderNumber = validatedArguments.path("orderId").asText("").trim();
            BigDecimal amount = validatedArguments.path("amount").decimalValue();
            if (amount.compareTo(BigDecimal.ZERO) <= 0) {
                return new PolicyEvaluationResult(
                        PolicyDecisionType.DENY,
                        "Refund amount must be positive.",
                        null,
                        effectiveVersion
                );
            }
            DemonstrationOrder order = orderRepository
                    .findByTenantIdAndOrderNumberIgnoreCase(user.tenantId(), orderNumber)
                    .orElse(null);
            if (order == null) {
                return new PolicyEvaluationResult(
                        PolicyDecisionType.DENY,
                        "Associated order '" + orderNumber + "' does not exist for this tenant.",
                        null,
                        effectiveVersion
                );
            }
            if (amount.compareTo(order.getTotalAmount()) > 0) {
                return new PolicyEvaluationResult(
                        PolicyDecisionType.DENY,
                        "Requested refund amount (" + amount + ") exceeds order total (" + order.getTotalAmount() + " " + order.getCurrency() + ").",
                        null,
                        effectiveVersion
                );
            }
        }

        // 7. Approval requirements
        for (Policy policy : applicable) {
            if (!matchesScope(policy, tool, user)) {
                continue;
            }
            if (policy.getRuleType() == PolicyRuleType.APPROVAL_REQUIRED) {
                JsonNode cfg = parseConfig(policy.getConfigJson());
                if (cfg.path("requireApproval").asBoolean(true)) {
                    return new PolicyEvaluationResult(
                            PolicyDecisionType.REQUIRE_APPROVAL,
                            "Policy '" + policy.getName() + "' requires human approval before executing '" + tool.getName() + "'.",
                            policy.getId(),
                            effectiveVersion
                    );
                }
            }
            if (policy.getRuleType() == PolicyRuleType.MAX_AMOUNT) {
                JsonNode cfg = parseConfig(policy.getConfigJson());
                if (cfg.hasNonNull("requireApprovalAbove") && validatedArguments.has("amount") && validatedArguments.get("amount").isNumber()) {
                    BigDecimal threshold = cfg.get("requireApprovalAbove").decimalValue();
                    BigDecimal requested = validatedArguments.get("amount").decimalValue();
                    if (requested.compareTo(threshold) > 0) {
                        return new PolicyEvaluationResult(
                                PolicyDecisionType.REQUIRE_APPROVAL,
                                "Amount " + requested + " exceeds automatic execution threshold (" + threshold + "); human approval is required.",
                                policy.getId(),
                                effectiveVersion
                        );
                    }
                }
            }
            if (policy.getRuleType() == PolicyRuleType.RISK_THRESHOLD) {
                JsonNode cfg = parseConfig(policy.getConfigJson());
                String maxAutoStr = cfg.path("maxAutoApproveRisk").asText("");
                if (!maxAutoStr.isBlank()) {
                    RiskLevel maxAuto = RiskLevel.valueOf(maxAutoStr.toUpperCase());
                    if (tool.getRiskLevel().getSeverity() > maxAuto.getSeverity()) {
                        return new PolicyEvaluationResult(
                                PolicyDecisionType.REQUIRE_APPROVAL,
                                "Tool risk level " + tool.getRiskLevel() + " exceeds automatic execution threshold (" + maxAuto + ").",
                                policy.getId(),
                                effectiveVersion
                        );
                    }
                }
            }
        }

        if (tool.isRequiresApproval()) {
            return new PolicyEvaluationResult(
                    PolicyDecisionType.REQUIRE_APPROVAL,
                    "Tool '" + tool.getName() + "' is configured to require human approval before execution.",
                    null,
                    effectiveVersion
            );
        }

        // 8. Final ALLOW decision
        return new PolicyEvaluationResult(
                PolicyDecisionType.ALLOW,
                "User role " + user.role() + " is authorized and operation satisfies all active tenant policies.",
                null,
                effectiveVersion
        );
    }

    private List<Policy> findApplicablePolicies(UUID tenantId, String toolName) {
        return policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(tenantId).stream()
                .filter(p -> p.getApplicableToolName() == null
                        || p.getApplicableToolName().isBlank()
                        || p.getApplicableToolName().equalsIgnoreCase(toolName))
                .toList();
    }

    private int calculateVersionHash(List<Policy> applicable) {
        int versionSum = applicable.stream().mapToInt(Policy::getVersion).sum();
        return applicable.size() * 10000 + versionSum;
    }

    private boolean matchesScope(Policy policy, ToolDefinition tool, AuthenticatedUser user) {
        return matchesToolAndRisk(policy, tool)
                && (policy.getApplicableRole() == null || policy.getApplicableRole() == user.role());
    }

    private boolean matchesToolAndRisk(Policy policy, ToolDefinition tool) {
        boolean toolMatches = policy.getApplicableToolName() == null
                || policy.getApplicableToolName().isBlank()
                || policy.getApplicableToolName().equalsIgnoreCase(tool.getName());
        boolean riskMatches = policy.getRiskLevel() == null || policy.getRiskLevel() == tool.getRiskLevel();
        return toolMatches && riskMatches;
    }

    private JsonNode parseConfig(String configJson) {
        try {
            return objectMapper.readTree(configJson);
        } catch (Exception ex) {
            return objectMapper.createObjectNode();
        }
    }
}
