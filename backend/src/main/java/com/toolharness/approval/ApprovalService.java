package com.toolharness.approval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.approval.dto.ApprovalResponse;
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
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolDefinitionRepository;
import com.toolharness.user.User;
import com.toolharness.user.UserRepository;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApprovalService {

    private final ApprovalRequestRepository approvalRepository;
    private final ToolExecutionRepository executionRepository;
    private final ToolDefinitionRepository toolRepository;
    private final UserRepository userRepository;
    private final SnapshotHasher snapshotHasher;
    private final PolicyEvaluationService policyEvaluationService;
    private final ExecutionService executionService;
    private final ApprovalStateMaintenanceService maintenanceService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public ApprovalService(
            ApprovalRequestRepository approvalRepository,
            ToolExecutionRepository executionRepository,
            ToolDefinitionRepository toolRepository,
            UserRepository userRepository,
            SnapshotHasher snapshotHasher,
            PolicyEvaluationService policyEvaluationService,
            ExecutionService executionService,
            ApprovalStateMaintenanceService maintenanceService,
            AuditService auditService,
            ObjectMapper objectMapper
    ) {
        this.approvalRepository = approvalRepository;
        this.executionRepository = executionRepository;
        this.toolRepository = toolRepository;
        this.userRepository = userRepository;
        this.snapshotHasher = snapshotHasher;
        this.policyEvaluationService = policyEvaluationService;
        this.executionService = executionService;
        this.maintenanceService = maintenanceService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public Page<ApprovalResponse> listApprovals(UUID tenantId, ApprovalStatus status, Pageable pageable) {
        Map<UUID, String> usernames = userRepository.findAllByTenantId(tenantId).stream()
                .collect(Collectors.toMap(User::getId, User::getEmail));

        Page<ApprovalRequest> page = status != null
                ? approvalRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status, pageable)
                : approvalRepository.findByTenantIdOrderByCreatedAtDesc(tenantId, pageable);

        return page.map(a -> {
            ToolExecution exec = executionRepository.findByIdAndTenantId(a.getExecutionId(), tenantId).orElse(null);
            return ApprovalResponse.from(
                    a,
                    usernames.getOrDefault(a.getRequestingUserId(), "unknown"),
                    a.getReviewerUserId() != null ? usernames.getOrDefault(a.getReviewerUserId(), "unknown") : null,
                    exec
            );
        });
    }

    @Transactional(readOnly = true)
    public ApprovalResponse getApproval(UUID tenantId, UUID approvalId) {
        ApprovalRequest approval = approvalRepository.findByIdAndTenantId(approvalId, tenantId)
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "APPROVAL_NOT_FOUND", "Approval request not found"));
        return toResponse(approval);
    }

    @Transactional(noRollbackFor = ToolHarnessException.class)
    public ApprovalResponse approve(AuthenticatedUser reviewer, UUID approvalId, String comment) {
        if (!reviewer.hasApprovalAuthority()) {
            throw new ToolHarnessException(
                    HttpStatus.FORBIDDEN,
                    "APPROVAL_FORBIDDEN",
                    "Current user does not have approval authority"
            );
        }

        ApprovalRequest approval = approvalRepository.findByIdAndTenantIdForUpdate(approvalId, reviewer.tenantId())
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "APPROVAL_NOT_FOUND", "Approval request not found"));

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new ToolHarnessException(
                    HttpStatus.CONFLICT,
                    "APPROVAL_ALREADY_DECIDED",
                    "Approval request is already in status " + approval.getStatus()
            );
        }

        if (approval.getRequestingUserId().equals(reviewer.userId())) {
            throw new ToolHarnessException(
                    HttpStatus.FORBIDDEN,
                    "SELF_APPROVAL_PROHIBITED",
                    "Requesters cannot approve their own action requests"
            );
        }

        if (approval.getExpiresAt() != null && Instant.now().isAfter(approval.getExpiresAt())) {
            String reason = "Approval request expired before review";
            maintenanceService.markExpired(approval.getId(), approval.getExecutionId(), reviewer, reason, AuditEventType.APPROVAL_REJECTED);
            throw new ToolHarnessException(HttpStatus.CONFLICT, "APPROVAL_EXPIRED", reason);
        }

        ToolExecution execution = executionRepository.findByIdAndTenantIdForUpdate(approval.getExecutionId(), reviewer.tenantId())
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "EXECUTION_NOT_FOUND", "Associated execution not found"));

        if (execution.getStatus() != ExecutionStatus.PENDING_APPROVAL) {
            throw new ToolHarnessException(
                    HttpStatus.CONFLICT,
                    "EXECUTION_NOT_PENDING",
                    "Associated execution is already in status " + execution.getStatus()
            );
        }

        // Verify immutable snapshot payload and SHA-256 hash
        String expectedPayload = snapshotHasher.buildSnapshotPayload(
                execution.getId(),
                execution.getTenantId(),
                execution.getRequestingUserId(),
                approval.getToolId(),
                approval.getToolName(),
                execution.getValidatedArgumentsJson(),
                approval.getPolicyVersion()
        );
        if (!expectedPayload.equals(approval.getSnapshotPayload())
                || !snapshotHasher.matches(approval.getSnapshotHash(), expectedPayload)) {
            auditService.record(
                    reviewer.tenantId(), reviewer.userId(), reviewer.email(),
                    AuditEventType.APPROVAL_REJECTED,
                    execution.getId(), approval.getId(), approval.getToolId(), approval.getToolName(), "DENY",
                    "Approval snapshot integrity verification failed",
                    null
            );
            throw new ToolHarnessException(
                    HttpStatus.CONFLICT,
                    "SNAPSHOT_INTEGRITY_FAILED",
                    "Action snapshot integrity verification failed; persisted action may have been altered"
            );
        }

        // Check policy version staleness
        int currentPolicyVersion = policyEvaluationService.computeEffectivePolicyVersion(reviewer.tenantId(), approval.getToolName());
        if (currentPolicyVersion != approval.getPolicyVersion()) {
            String reason = "Applicable policy changed from version " + approval.getPolicyVersion()
                    + " to " + currentPolicyVersion + "; stale approval invalidated.";
            maintenanceService.markExpired(
                    approval.getId(),
                    execution.getId(),
                    reviewer,
                    reason,
                    AuditEventType.APPROVAL_STALE_POLICY
            );
            throw new ToolHarnessException(HttpStatus.CONFLICT, "STALE_POLICY_VERSION", reason);
        }

        ToolDefinition tool = toolRepository.findByIdAndTenantId(approval.getToolId(), reviewer.tenantId())
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "TOOL_NOT_FOUND", "Tool definition not found"));

        User requester = userRepository.findByIdAndTenantIdWithTenant(approval.getRequestingUserId(), reviewer.tenantId())
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "REQUESTER_NOT_FOUND", "Requesting user not found"));

        AuthenticatedUser requesterPrincipal = new AuthenticatedUser(
                requester.getId(),
                requester.getTenant().getId(),
                requester.getTenant().getSlug(),
                requester.getTenant().getName(),
                requester.getUsername(),
                requester.getEmail(),
                requester.getFullName(),
                requester.getRole(),
                requester.isCanApprove(),
                requester.isActive()
        );

        JsonNode argsNode;
        try {
            argsNode = objectMapper.readTree(execution.getValidatedArgumentsJson());
        } catch (Exception ex) {
            throw new ToolHarnessException(HttpStatus.CONFLICT, "INVALID_PERSISTED_ARGS", "Persisted arguments are invalid");
        }

        // Re-evaluate against current authorization & tool availability before execution
        PolicyEvaluationResult reeval = policyEvaluationService.evaluate(requesterPrincipal, tool, argsNode);
        if (reeval.decision() == PolicyDecisionType.DENY) {
            maintenanceService.markDeniedOnReevaluation(approval.getId(), execution.getId(), reviewer, reeval.reason());
            throw new ToolHarnessException(HttpStatus.CONFLICT, "REEVALUATION_DENIED", reeval.reason());
        }

        approval.setStatus(ApprovalStatus.APPROVED);
        approval.setReviewerUserId(reviewer.userId());
        approval.setReviewComment(comment != null && !comment.isBlank() ? comment.trim() : null);
        approval.setReviewedAt(Instant.now());
        approval = approvalRepository.save(approval);

        execution.transitionTo(ExecutionStatus.APPROVED);
        execution = executionRepository.save(execution);

        auditService.record(
                reviewer.tenantId(), reviewer.userId(), reviewer.email(),
                AuditEventType.APPROVAL_GRANTED,
                execution.getId(), approval.getId(), tool.getId(), tool.getName(), "ALLOW",
                "Approval granted for '" + tool.getName() + "'",
                Map.of("snapshotHash", approval.getSnapshotHash(), "policyVersion", approval.getPolicyVersion())
        );

        executionService.executeApproved(execution, tool, reviewer.email(), reviewer.userId());

        return toResponse(approval);
    }

    @Transactional
    public ApprovalResponse reject(AuthenticatedUser reviewer, UUID approvalId, String comment) {
        if (!reviewer.hasApprovalAuthority()) {
            throw new ToolHarnessException(
                    HttpStatus.FORBIDDEN,
                    "APPROVAL_FORBIDDEN",
                    "Current user does not have approval authority"
            );
        }

        ApprovalRequest approval = approvalRepository.findByIdAndTenantIdForUpdate(approvalId, reviewer.tenantId())
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "APPROVAL_NOT_FOUND", "Approval request not found"));

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new ToolHarnessException(
                    HttpStatus.CONFLICT,
                    "APPROVAL_ALREADY_DECIDED",
                    "Approval request is already in status " + approval.getStatus()
            );
        }

        ToolExecution execution = executionRepository.findByIdAndTenantIdForUpdate(approval.getExecutionId(), reviewer.tenantId())
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "EXECUTION_NOT_FOUND", "Associated execution not found"));

        if (execution.getStatus() != ExecutionStatus.PENDING_APPROVAL) {
            throw new ToolHarnessException(
                    HttpStatus.CONFLICT,
                    "EXECUTION_NOT_PENDING",
                    "Associated execution is already in status " + execution.getStatus()
            );
        }

        String reviewComment = (comment != null && !comment.isBlank()) ? comment.trim() : "Rejected by reviewer";
        approval.setStatus(ApprovalStatus.REJECTED);
        approval.setReviewerUserId(reviewer.userId());
        approval.setReviewComment(reviewComment);
        approval.setReviewedAt(Instant.now());
        approval = approvalRepository.save(approval);

        execution.transitionTo(ExecutionStatus.REJECTED);
        execution.setErrorCode("APPROVAL_REJECTED");
        execution.setErrorMessage(reviewComment);
        executionRepository.save(execution);

        auditService.record(
                reviewer.tenantId(), reviewer.userId(), reviewer.email(),
                AuditEventType.APPROVAL_REJECTED,
                execution.getId(), approval.getId(), approval.getToolId(), approval.getToolName(), "DENY",
                "Approval rejected for '" + approval.getToolName() + "': " + reviewComment,
                Map.of("snapshotHash", approval.getSnapshotHash())
        );

        return toResponse(approval);
    }

    private ApprovalResponse toResponse(ApprovalRequest approval) {
        String requester = userRepository.findByIdAndTenantIdWithTenant(approval.getRequestingUserId(), approval.getTenantId())
                .map(User::getEmail)
                .orElse("unknown");
        String reviewer = approval.getReviewerUserId() != null
                ? userRepository.findByIdAndTenantIdWithTenant(approval.getReviewerUserId(), approval.getTenantId())
                        .map(User::getEmail)
                        .orElse("unknown")
                : null;
        ToolExecution execution = executionRepository.findByIdAndTenantId(approval.getExecutionId(), approval.getTenantId())
                .orElse(null);
        return ApprovalResponse.from(approval, requester, reviewer, execution);
    }
}
