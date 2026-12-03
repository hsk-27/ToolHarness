package com.toolharness.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.audit.AuditEventType;
import com.toolharness.audit.AuditService;
import com.toolharness.exception.ToolHarnessException;
import com.toolharness.execution.ExecutionService;
import com.toolharness.execution.ExecutionStatus;
import com.toolharness.execution.ToolExecution;
import com.toolharness.execution.ToolExecutionRepository;
import com.toolharness.policy.PolicyDecisionType;
import com.toolharness.policy.PolicyEvaluationResult;
import com.toolharness.policy.PolicyEvaluationService;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.tenant.Tenant;
import com.toolharness.tool.RiskLevel;
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolDefinitionRepository;
import com.toolharness.user.Role;
import com.toolharness.user.User;
import com.toolharness.user.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ApprovalServiceTest {

    private ApprovalRequestRepository approvalRepository;
    private ToolExecutionRepository executionRepository;
    private ToolDefinitionRepository toolRepository;
    private UserRepository userRepository;
    private SnapshotHasher snapshotHasher;
    private PolicyEvaluationService policyEvaluationService;
    private ExecutionService executionService;
    private ApprovalStateMaintenanceService maintenanceService;
    private AuditService auditService;
    private ApprovalService approvalService;

    private final UUID tenantId = UUID.randomUUID();
    private final UUID requesterId = UUID.randomUUID();
    private final UUID approverId = UUID.randomUUID();
    private final UUID toolId = UUID.randomUUID();
    private final UUID executionId = UUID.randomUUID();
    private final UUID approvalId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        approvalRepository = mock(ApprovalRequestRepository.class);
        executionRepository = mock(ToolExecutionRepository.class);
        toolRepository = mock(ToolDefinitionRepository.class);
        userRepository = mock(UserRepository.class);
        ObjectMapper mapper = new ObjectMapper();
        snapshotHasher = new SnapshotHasher(mapper);
        policyEvaluationService = mock(PolicyEvaluationService.class);
        executionService = mock(ExecutionService.class);
        maintenanceService = mock(ApprovalStateMaintenanceService.class);
        auditService = mock(AuditService.class);

        approvalService = new ApprovalService(
                approvalRepository, executionRepository, toolRepository, userRepository,
                snapshotHasher, policyEvaluationService, executionService,
                maintenanceService, auditService, mapper
        );
    }

    @Test
    void operatorWithoutApprovalAuthorityCannotApprove() {
        AuthenticatedUser operator = actor(requesterId, Role.OPERATOR, false);
        assertThatThrownBy(() -> approvalService.approve(operator, approvalId, "ok"))
                .isInstanceOf(ToolHarnessException.class)
                .hasMessageContaining("approval authority");
    }

    @Test
    void requesterCannotSelfApproveEvenIfAdmin() {
        AuthenticatedUser selfAdmin = actor(requesterId, Role.ADMIN, true);
        ApprovalRequest pending = buildPendingApproval("{\"amount\":500,\"orderId\":\"ORD-1001\",\"reason\":\"Defective\"}", 10001);
        when(approvalRepository.findByIdAndTenantIdForUpdate(approvalId, tenantId)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> approvalService.approve(selfAdmin, approvalId, "self"))
                .isInstanceOf(ToolHarnessException.class)
                .hasMessageContaining("own action requests");
        verify(executionService, never()).executeApproved(any(), any(), any(), any());
    }

    @Test
    void repeatedApprovalIsRejected() {
        AuthenticatedUser approver = actor(approverId, Role.APPROVER, true);
        ApprovalRequest alreadyApproved = buildPendingApproval("{\"amount\":500,\"orderId\":\"ORD-1001\",\"reason\":\"Defective\"}", 10001);
        alreadyApproved.setStatus(ApprovalStatus.APPROVED);
        when(approvalRepository.findByIdAndTenantIdForUpdate(approvalId, tenantId)).thenReturn(Optional.of(alreadyApproved));

        assertThatThrownBy(() -> approvalService.approve(approver, approvalId, "again"))
                .isInstanceOf(ToolHarnessException.class)
                .hasMessageContaining("already in status APPROVED");
    }

    @Test
    void modifiedSnapshotPayloadIsRejected() {
        AuthenticatedUser approver = actor(approverId, Role.APPROVER, true);
        String originalArgs = "{\"amount\":500,\"orderId\":\"ORD-1001\",\"reason\":\"Defective\"}";
        ApprovalRequest approval = buildPendingApproval(originalArgs, 10001);
        ToolExecution execution = buildPendingExecution("{\"amount\":9999,\"orderId\":\"ORD-1001\",\"reason\":\"Tampered\"}");

        when(approvalRepository.findByIdAndTenantIdForUpdate(approvalId, tenantId)).thenReturn(Optional.of(approval));
        when(executionRepository.findByIdAndTenantIdForUpdate(executionId, tenantId)).thenReturn(Optional.of(execution));

        assertThatThrownBy(() -> approvalService.approve(approver, approvalId, "approve"))
                .isInstanceOf(ToolHarnessException.class)
                .hasMessageContaining("integrity verification failed");
        verify(executionService, never()).executeApproved(any(), any(), any(), any());
    }

    @Test
    void stalePolicyVersionInvalidatesApproval() {
        AuthenticatedUser approver = actor(approverId, Role.APPROVER, true);
        String args = "{\"amount\":500,\"orderId\":\"ORD-1001\",\"reason\":\"Defective\"}";
        ApprovalRequest approval = buildPendingApproval(args, 10001);
        ToolExecution execution = buildPendingExecution(args);

        when(approvalRepository.findByIdAndTenantIdForUpdate(approvalId, tenantId)).thenReturn(Optional.of(approval));
        when(executionRepository.findByIdAndTenantIdForUpdate(executionId, tenantId)).thenReturn(Optional.of(execution));
        when(policyEvaluationService.computeEffectivePolicyVersion(tenantId, "request_refund")).thenReturn(10002);

        assertThatThrownBy(() -> approvalService.approve(approver, approvalId, "approve"))
                .isInstanceOf(ToolHarnessException.class)
                .hasMessageContaining("stale approval invalidated");
        verify(maintenanceService).markExpired(eq(approvalId), eq(executionId), eq(approver), any(), eq(AuditEventType.APPROVAL_STALE_POLICY));
        verify(executionService, never()).executeApproved(any(), any(), any(), any());
    }

    @Test
    void validApprovalExecutesPersistedActionOnce() {
        AuthenticatedUser approver = actor(approverId, Role.APPROVER, true);
        String args = "{\"amount\":500,\"orderId\":\"ORD-1001\",\"reason\":\"Defective\"}";
        ApprovalRequest approval = buildPendingApproval(args, 10001);
        ToolExecution execution = buildPendingExecution(args);

        ToolDefinition tool = new ToolDefinition();
        tool.setId(toolId);
        tool.setTenantId(tenantId);
        tool.setName("request_refund");

        Tenant t = new Tenant(tenantId, "acme", "Acme");
        User requester = new User();
        requester.setId(requesterId);
        requester.setTenant(t);
        requester.setUsername("operator");
        requester.setEmail("operator@acme.test");
        requester.setFullName("Operator");
        requester.setRole(Role.OPERATOR);
        requester.setActive(true);

        when(approvalRepository.findByIdAndTenantIdForUpdate(approvalId, tenantId)).thenReturn(Optional.of(approval));
        when(executionRepository.findByIdAndTenantIdForUpdate(executionId, tenantId)).thenReturn(Optional.of(execution));
        when(policyEvaluationService.computeEffectivePolicyVersion(tenantId, "request_refund")).thenReturn(10001);
        when(toolRepository.findByIdAndTenantId(toolId, tenantId)).thenReturn(Optional.of(tool));
        when(userRepository.findByIdAndTenantIdWithTenant(requesterId, tenantId)).thenReturn(Optional.of(requester));
        when(policyEvaluationService.evaluate(any(), eq(tool), any()))
                .thenReturn(new PolicyEvaluationResult(PolicyDecisionType.REQUIRE_APPROVAL, "Approved workflow", null, 10001));
        when(approvalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(executionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = approvalService.approve(approver, approvalId, "Verified order");
        assertThat(response.status()).isEqualTo(ApprovalStatus.APPROVED);
        verify(executionService).executeApproved(eq(execution), eq(tool), eq("approver@acme.test"), eq(approverId));
    }

    @Test
    void validRejectionDoesNotInvokeExecutor() {
        AuthenticatedUser approver = actor(approverId, Role.APPROVER, true);
        String args = "{\"amount\":500,\"orderId\":\"ORD-1001\",\"reason\":\"Defective\"}";
        ApprovalRequest approval = buildPendingApproval(args, 10001);
        ToolExecution execution = buildPendingExecution(args);

        when(approvalRepository.findByIdAndTenantIdForUpdate(approvalId, tenantId)).thenReturn(Optional.of(approval));
        when(executionRepository.findByIdAndTenantIdForUpdate(executionId, tenantId)).thenReturn(Optional.of(execution));
        when(approvalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(executionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = approvalService.reject(approver, approvalId, "Insufficient evidence");
        assertThat(response.status()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.REJECTED);
        verify(executionService, never()).executeApproved(any(), any(), any(), any());
    }

    private AuthenticatedUser actor(UUID uid, Role role, boolean canApprove) {
        return new AuthenticatedUser(uid, tenantId, "acme", "Acme", role.name().toLowerCase(),
                role.name().toLowerCase() + "@acme.test", role.name(), role, canApprove, true);
    }

    private ApprovalRequest buildPendingApproval(String canonicalArgs, int policyVersion) {
        String payload = snapshotHasher.buildSnapshotPayload(
                executionId, tenantId, requesterId, toolId, "request_refund", canonicalArgs, policyVersion
        );
        ApprovalRequest a = new ApprovalRequest();
        a.setId(approvalId);
        a.setTenantId(tenantId);
        a.setExecutionId(executionId);
        a.setRequestingUserId(requesterId);
        a.setToolId(toolId);
        a.setToolName("request_refund");
        a.setActionDescription("Refund 500");
        a.setRiskLevel(RiskLevel.HIGH);
        a.setProposedArgumentsJson(canonicalArgs);
        a.setSnapshotPayload(payload);
        a.setSnapshotHash(snapshotHasher.sha256(payload));
        a.setPolicyDecision(PolicyDecisionType.REQUIRE_APPROVAL);
        a.setPolicyVersion(policyVersion);
        a.setStatus(ApprovalStatus.PENDING);
        a.setExpiresAt(Instant.now().plus(1, ChronoUnit.HOURS));
        return a;
    }

    private ToolExecution buildPendingExecution(String canonicalArgs) {
        ToolExecution e = new ToolExecution();
        e.setId(executionId);
        e.setTenantId(tenantId);
        e.setRequestingUserId(requesterId);
        e.setToolId(toolId);
        e.setToolName("request_refund");
        e.setProposedArgumentsJson(canonicalArgs);
        e.setValidatedArgumentsJson(canonicalArgs);
        e.setValidationPassed(true);
        e.setPolicyDecision(PolicyDecisionType.REQUIRE_APPROVAL);
        e.setPolicyVersion(10001);
        e.setStatus(ExecutionStatus.PENDING_APPROVAL);
        return e;
    }
}
