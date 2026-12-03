package com.toolharness.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.approval.ApprovalRequestRepository;
import com.toolharness.approval.SnapshotHasher;
import com.toolharness.audit.AuditService;
import com.toolharness.policy.PolicyDecisionRepository;
import com.toolharness.policy.PolicyDecisionType;
import com.toolharness.policy.PolicyEvaluationResult;
import com.toolharness.policy.PolicyEvaluationService;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.tool.JsonSchemaValidationService;
import com.toolharness.tool.OperationType;
import com.toolharness.tool.RiskLevel;
import com.toolharness.tool.ToolCategory;
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolDefinitionRepository;
import com.toolharness.tool.ToolExecutor;
import com.toolharness.tool.ToolExecutorRegistry;
import com.toolharness.user.Role;
import com.toolharness.user.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExecutionServiceTest {

    private ToolExecutionRepository executionRepository;
    private ToolDefinitionRepository toolRepository;
    private ToolExecutor executor;
    private PolicyEvaluationService policyEvaluationService;
    private PolicyDecisionRepository policyDecisionRepository;
    private ApprovalRequestRepository approvalRepository;
    private AuditService auditService;
    private UserRepository userRepository;
    private ExecutionService executionService;

    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID toolId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        executionRepository = mock(ToolExecutionRepository.class);
        toolRepository = mock(ToolDefinitionRepository.class);
        executor = mock(ToolExecutor.class);
        when(executor.executorKey()).thenReturn("lookup_order");
        ToolExecutorRegistry registry = new ToolExecutorRegistry(List.of(executor));
        ObjectMapper mapper = new ObjectMapper();
        JsonSchemaValidationService validationService = new JsonSchemaValidationService(mapper);
        policyEvaluationService = mock(PolicyEvaluationService.class);
        policyDecisionRepository = mock(PolicyDecisionRepository.class);
        approvalRepository = mock(ApprovalRequestRepository.class);
        auditService = mock(AuditService.class);
        userRepository = mock(UserRepository.class);

        executionService = new ExecutionService(
                executionRepository, toolRepository, registry, validationService,
                policyEvaluationService, policyDecisionRepository, approvalRepository,
                new SnapshotHasher(mapper), auditService, userRepository, mapper
        );

        when(executionRepository.save(any())).thenAnswer(inv -> {
            ToolExecution e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(UUID.randomUUID());
            }
            return e;
        });
    }

    @Test
    void returnsExistingExecutionForRepeatedIdempotencyKey() {
        ToolExecution existing = new ToolExecution();
        existing.setId(UUID.randomUUID());
        existing.setTenantId(tenantId);
        existing.setRequestingUserId(userId);
        existing.setToolName("lookup_order");
        existing.setStatus(ExecutionStatus.SUCCEEDED);

        when(executionRepository.findByTenantIdAndIdempotencyKey(tenantId, "key-123")).thenReturn(Optional.of(existing));

        var res = executionService.proposeAndProcess(operator(), null, null, "lookup_order", "{\"orderId\":\"ORD-1001\"}", "key-123");
        assertThat(res.id()).isEqualTo(existing.getId());
        verify(executor, never()).execute(any());
    }

    @Test
    void executorFailurePersistsFailedStateWithoutSwallowing() {
        ToolDefinition tool = validTool();
        when(toolRepository.findByTenantIdAndName(tenantId, "lookup_order")).thenReturn(Optional.of(tool));
        when(policyEvaluationService.evaluate(any(), any(), any()))
                .thenReturn(new PolicyEvaluationResult(PolicyDecisionType.ALLOW, "Allowed", null, 1));
        when(executor.execute(any())).thenThrow(new RuntimeException("Simulated database error"));

        var res = executionService.proposeAndProcess(operator(), null, null, "lookup_order", "{\"orderId\":\"ORD-1001\"}", null);
        assertThat(res.status()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(res.errorCode()).isEqualTo("EXECUTOR_ERROR");
    }

    @Test
    void unregisteredToolIsDeniedAndNeverExecuted() {
        when(toolRepository.findByTenantIdAndName(tenantId, "unknown_shell")).thenReturn(Optional.empty());

        var res = executionService.proposeAndProcess(operator(), null, null, "unknown_shell", "{}", null);
        assertThat(res.status()).isEqualTo(ExecutionStatus.DENIED);
        assertThat(res.policyDecision()).isEqualTo(PolicyDecisionType.DENY);
        verify(executor, never()).execute(any());
    }

    @Test
    void validAllowedToolExecutesAndSucceeds() {
        ToolDefinition tool = validTool();
        when(toolRepository.findByTenantIdAndName(tenantId, "lookup_order")).thenReturn(Optional.of(tool));
        when(policyEvaluationService.evaluate(any(), any(), any()))
                .thenReturn(new PolicyEvaluationResult(PolicyDecisionType.ALLOW, "Allowed", null, 1));
        when(executor.execute(any())).thenReturn(Map.of("orderId", "ORD-1001"));

        var res = executionService.proposeAndProcess(operator(), null, null, "lookup_order", "{\"orderId\":\"ORD-1001\"}", null);
        assertThat(res.status()).isEqualTo(ExecutionStatus.SUCCEEDED);
        assertThat(res.resultJson()).contains("ORD-1001");
    }

    private AuthenticatedUser operator() {
        return new AuthenticatedUser(userId, tenantId, "acme", "Acme", "operator",
                "operator@acme.test", "Operator", Role.OPERATOR, false, true);
    }

    private ToolDefinition validTool() {
        ToolDefinition t = new ToolDefinition();
        t.setId(toolId);
        t.setTenantId(tenantId);
        t.setName("lookup_order");
        t.setDisplayName("Lookup Order");
        t.setDescription("Lookup");
        t.setCategory(ToolCategory.READ);
        t.setOperationType(OperationType.READ);
        t.setRiskLevel(RiskLevel.LOW);
        t.setInputSchema("{\"type\":\"object\",\"properties\":{\"orderId\":{\"type\":\"string\"}},\"required\":[\"orderId\"],\"additionalProperties\":false}");
        t.setEnabled(true);
        t.setExecutorKey("lookup_order");
        return t;
    }
}
