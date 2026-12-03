package com.toolharness.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.domain.DemonstrationOrder;
import com.toolharness.domain.DemonstrationOrderRepository;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.tool.OperationType;
import com.toolharness.tool.RiskLevel;
import com.toolharness.tool.ToolCategory;
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolExecutor;
import com.toolharness.tool.ToolExecutorRegistry;
import com.toolharness.user.Role;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PolicyEvaluationServiceTest {

    private PolicyRepository policyRepository;
    private DemonstrationOrderRepository orderRepository;
    private PolicyEvaluationService evaluationService;
    private ObjectMapper objectMapper;

    private final UUID tenantId = UUID.randomUUID();
    private final UUID otherTenantId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        policyRepository = mock(PolicyRepository.class);
        orderRepository = mock(DemonstrationOrderRepository.class);
        objectMapper = new ObjectMapper();

        ToolExecutor lookupExec = stubExecutor("lookup_order");
        ToolExecutor refundExec = stubExecutor("request_refund");
        ToolExecutorRegistry registry = new ToolExecutorRegistry(List.of(lookupExec, refundExec));

        evaluationService = new PolicyEvaluationService(policyRepository, registry, orderRepository, objectMapper);
    }

    @Test
    void lowRiskAuthorizedUserReturnsAllow() throws Exception {
        AuthenticatedUser operator = user(tenantId, Role.OPERATOR);
        ToolDefinition tool = tool(tenantId, "lookup_order", ToolCategory.READ, OperationType.READ, RiskLevel.LOW, false, true, "lookup_order");
        when(policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(tenantId))
                .thenReturn(List.of(roleAllowedPolicy(tenantId)));

        var result = evaluationService.evaluate(operator, tool, objectMapper.readTree("{\"orderId\":\"ORD-1001\"}"));
        assertThat(result.decision()).isEqualTo(PolicyDecisionType.ALLOW);
    }

    @Test
    void viewerUserIsDenied() throws Exception {
        AuthenticatedUser viewer = user(tenantId, Role.VIEWER);
        ToolDefinition tool = tool(tenantId, "lookup_order", ToolCategory.READ, OperationType.READ, RiskLevel.LOW, false, true, "lookup_order");
        when(policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(tenantId)).thenReturn(List.of());

        var result = evaluationService.evaluate(viewer, tool, objectMapper.readTree("{\"orderId\":\"ORD-1001\"}"));
        assertThat(result.decision()).isEqualTo(PolicyDecisionType.DENY);
    }

    @Test
    void prohibitedToolDeniesEvenIfApprovalPolicyPresent() throws Exception {
        AuthenticatedUser admin = user(tenantId, Role.ADMIN);
        ToolDefinition tool = tool(tenantId, "delete_customer", ToolCategory.ADMINISTRATIVE, OperationType.WRITE, RiskLevel.CRITICAL, true, true, null);

        Policy approvalReq = policy("req-approval", PolicyRuleType.APPROVAL_REQUIRED, "delete_customer", "{\"requireApproval\":true}", 5);
        Policy prohibited = policy("prohibit-delete", PolicyRuleType.TOOL_PROHIBITED, "delete_customer", "{\"prohibited\":true}", 10);
        when(policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(tenantId))
                .thenReturn(List.of(approvalReq, prohibited));

        var result = evaluationService.evaluate(admin, tool, objectMapper.readTree("{\"customerId\":\"CUST-1\"}"));
        assertThat(result.decision()).isEqualTo(PolicyDecisionType.DENY);
    }

    @Test
    void refundWithinLimitRequiresApproval() throws Exception {
        AuthenticatedUser operator = user(tenantId, Role.OPERATOR);
        ToolDefinition tool = tool(tenantId, "request_refund", ToolCategory.FINANCIAL, OperationType.WRITE, RiskLevel.HIGH, true, true, "request_refund");

        DemonstrationOrder order = new DemonstrationOrder();
        order.setTenantId(tenantId);
        order.setOrderNumber("ORD-1001");
        order.setTotalAmount(new BigDecimal("649.00"));
        order.setCurrency("USD");
        when(orderRepository.findByTenantIdAndOrderNumberIgnoreCase(tenantId, "ORD-1001")).thenReturn(Optional.of(order));

        Policy maxAmount = policy("max-refund", PolicyRuleType.MAX_AMOUNT, "request_refund", "{\"maxAmount\":1000,\"requireApprovalAbove\":0}", 10);
        Policy reqApproval = policy("req-approval", PolicyRuleType.APPROVAL_REQUIRED, "request_refund", "{\"requireApproval\":true}", 20);
        when(policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(tenantId))
                .thenReturn(List.of(roleAllowedPolicy(tenantId), maxAmount, reqApproval));

        var result = evaluationService.evaluate(operator, tool, objectMapper.readTree("{\"orderId\":\"ORD-1001\",\"amount\":500,\"reason\":\"Defective\"}"));
        assertThat(result.decision()).isEqualTo(PolicyDecisionType.REQUIRE_APPROVAL);
    }

    @Test
    void refundExceedingMaxAmountReturnsDeny() throws Exception {
        AuthenticatedUser operator = user(tenantId, Role.OPERATOR);
        ToolDefinition tool = tool(tenantId, "request_refund", ToolCategory.FINANCIAL, OperationType.WRITE, RiskLevel.HIGH, true, true, "request_refund");

        Policy maxAmount = policy("max-refund", PolicyRuleType.MAX_AMOUNT, "request_refund", "{\"maxAmount\":1000,\"requireApprovalAbove\":0}", 10);
        when(policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(tenantId))
                .thenReturn(List.of(roleAllowedPolicy(tenantId), maxAmount));

        var result = evaluationService.evaluate(operator, tool, objectMapper.readTree("{\"orderId\":\"ORD-1001\",\"amount\":1500,\"reason\":\"Too large\"}"));
        assertThat(result.decision()).isEqualTo(PolicyDecisionType.DENY);
        assertThat(result.reason()).contains("exceeds configured policy limit");
    }

    @Test
    void disabledToolReturnsDeny() throws Exception {
        AuthenticatedUser admin = user(tenantId, Role.ADMIN);
        ToolDefinition tool = tool(tenantId, "lookup_order", ToolCategory.READ, OperationType.READ, RiskLevel.LOW, false, false, "lookup_order");
        when(policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(tenantId)).thenReturn(List.of());

        var result = evaluationService.evaluate(admin, tool, objectMapper.readTree("{\"orderId\":\"ORD-1001\"}"));
        assertThat(result.decision()).isEqualTo(PolicyDecisionType.DENY);
    }

    @Test
    void tenantMismatchReturnsDeny() throws Exception {
        AuthenticatedUser otherTenantUser = user(otherTenantId, Role.ADMIN);
        ToolDefinition tool = tool(tenantId, "lookup_order", ToolCategory.READ, OperationType.READ, RiskLevel.LOW, false, true, "lookup_order");
        when(policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(any())).thenReturn(List.of());

        var result = evaluationService.evaluate(otherTenantUser, tool, objectMapper.readTree("{\"orderId\":\"ORD-1001\"}"));
        assertThat(result.decision()).isEqualTo(PolicyDecisionType.DENY);
        assertThat(result.reason()).contains("Tenant mismatch");
    }

    private AuthenticatedUser user(UUID tid, Role role) {
        return new AuthenticatedUser(UUID.randomUUID(), tid, "acme", "Acme", role.name().toLowerCase(),
                role.name().toLowerCase() + "@acme.test", role.name(), role, role == Role.ADMIN || role == Role.APPROVER, true);
    }

    private ToolDefinition tool(UUID tid, String name, ToolCategory cat, OperationType op, RiskLevel risk, boolean reqApp, boolean enabled, String execKey) {
        ToolDefinition t = new ToolDefinition();
        t.setId(UUID.randomUUID());
        t.setTenantId(tid);
        t.setName(name);
        t.setDisplayName(name);
        t.setDescription(name);
        t.setCategory(cat);
        t.setOperationType(op);
        t.setRiskLevel(risk);
        t.setInputSchema("{}");
        t.setRequiresApproval(reqApp);
        t.setEnabled(enabled);
        t.setExecutorKey(execKey);
        return t;
    }

    private Policy roleAllowedPolicy(UUID tid) {
        Policy p = policy("roles", PolicyRuleType.ROLE_ALLOWED, null, "{\"allowedRoles\":[\"ADMIN\",\"OPERATOR\"]}", 50);
        p.setTenantId(tid);
        return p;
    }

    private Policy policy(String name, PolicyRuleType type, String toolName, String cfg, int priority) {
        Policy p = new Policy();
        p.setId(UUID.randomUUID());
        p.setTenantId(tenantId);
        p.setName(name);
        p.setDescription(name);
        p.setEnabled(true);
        p.setPriority(priority);
        p.setRuleType(type);
        p.setApplicableToolName(toolName);
        p.setConfigJson(cfg);
        p.setVersion(1);
        return p;
    }

    private ToolExecutor stubExecutor(String key) {
        return new ToolExecutor() {
            @Override public String executorKey() { return key; }
            @Override public Map<String, Object> execute(com.toolharness.tool.ToolExecutionContext context) { return Map.of(); }
        };
    }
}
