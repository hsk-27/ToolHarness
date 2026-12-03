package com.toolharness.approval;

import com.toolharness.audit.AuditEventType;
import com.toolharness.audit.AuditService;
import com.toolharness.execution.ExecutionStatus;
import com.toolharness.execution.ToolExecution;
import com.toolharness.execution.ToolExecutionRepository;
import com.toolharness.security.AuthenticatedUser;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Commits approval invalidations (expired, stale policy, snapshot tamper, re-evaluation denial)
 * in an isolated transaction before the caller returns a 409 Conflict error.
 */
@Service
public class ApprovalStateMaintenanceService {

    private final ApprovalRequestRepository approvalRepository;
    private final ToolExecutionRepository executionRepository;
    private final AuditService auditService;

    public ApprovalStateMaintenanceService(
            ApprovalRequestRepository approvalRepository,
            ToolExecutionRepository executionRepository,
            AuditService auditService
    ) {
        this.approvalRepository = approvalRepository;
        this.executionRepository = executionRepository;
        this.auditService = auditService;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void markExpired(UUID approvalId, UUID executionId, AuthenticatedUser reviewer, String reason, AuditEventType eventType) {
        ApprovalRequest approval = approvalRepository.findByIdAndTenantId(approvalId, reviewer.tenantId()).orElse(null);
        ToolExecution execution = executionRepository.findByIdAndTenantId(executionId, reviewer.tenantId()).orElse(null);
        if (approval != null && approval.getStatus() == ApprovalStatus.PENDING) {
            approval.setStatus(ApprovalStatus.EXPIRED);
            approval.setReviewerUserId(reviewer.userId());
            approval.setReviewComment(reason);
            approval.setReviewedAt(Instant.now());
            approvalRepository.save(approval);
        }
        if (execution != null && execution.getStatus() == ExecutionStatus.PENDING_APPROVAL) {
            execution.transitionTo(ExecutionStatus.REJECTED);
            execution.setErrorCode(eventType.name());
            execution.setErrorMessage(reason);
            executionRepository.save(execution);
        }
        auditService.record(
                reviewer.tenantId(), reviewer.userId(), reviewer.email(),
                eventType,
                executionId, approvalId,
                approval != null ? approval.getToolId() : null,
                approval != null ? approval.getToolName() : null,
                "DENY",
                reason,
                null
        );
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void markDeniedOnReevaluation(UUID approvalId, UUID executionId, AuthenticatedUser reviewer, String reason) {
        ApprovalRequest approval = approvalRepository.findByIdAndTenantId(approvalId, reviewer.tenantId()).orElse(null);
        ToolExecution execution = executionRepository.findByIdAndTenantId(executionId, reviewer.tenantId()).orElse(null);
        if (approval != null && approval.getStatus() == ApprovalStatus.PENDING) {
            approval.setStatus(ApprovalStatus.REJECTED);
            approval.setReviewerUserId(reviewer.userId());
            approval.setReviewComment(reason);
            approval.setReviewedAt(Instant.now());
            approvalRepository.save(approval);
        }
        if (execution != null && execution.getStatus() == ExecutionStatus.PENDING_APPROVAL) {
            execution.transitionTo(ExecutionStatus.DENIED);
            execution.setPolicyDecisionReason(reason);
            executionRepository.save(execution);
        }
        auditService.record(
                reviewer.tenantId(), reviewer.userId(), reviewer.email(),
                AuditEventType.POLICY_DECISION_DENY,
                executionId, approvalId,
                approval != null ? approval.getToolId() : null,
                approval != null ? approval.getToolName() : null,
                "DENY",
                "Approval denied during re-evaluation: " + reason,
                Map.of("phase", "APPROVAL_REEVALUATION")
        );
    }
}
