package com.toolharness.dashboard;

import com.toolharness.approval.ApprovalRequestRepository;
import com.toolharness.approval.ApprovalStatus;
import com.toolharness.audit.AuditEventRepository;
import com.toolharness.audit.AuditEventResponse;
import com.toolharness.dashboard.dto.DashboardRecentActivityResponse;
import com.toolharness.dashboard.dto.DashboardSummaryResponse;
import com.toolharness.execution.ExecutionService;
import com.toolharness.execution.ExecutionStatus;
import com.toolharness.execution.ToolExecutionRepository;
import com.toolharness.execution.dto.ExecutionResponse;
import com.toolharness.policy.PolicyRepository;
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolDefinitionRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {

    private final ToolExecutionRepository executionRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final ToolDefinitionRepository toolRepository;
    private final PolicyRepository policyRepository;
    private final AuditEventRepository auditRepository;
    private final ExecutionService executionService;

    public DashboardService(
            ToolExecutionRepository executionRepository,
            ApprovalRequestRepository approvalRepository,
            ToolDefinitionRepository toolRepository,
            PolicyRepository policyRepository,
            AuditEventRepository auditRepository,
            ExecutionService executionService
    ) {
        this.executionRepository = executionRepository;
        this.approvalRepository = approvalRepository;
        this.toolRepository = toolRepository;
        this.policyRepository = policyRepository;
        this.auditRepository = auditRepository;
        this.executionService = executionService;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(UUID tenantId) {
        long totalExecutions = executionRepository.countByTenantId(tenantId);
        long succeededExecutions = executionRepository.countByTenantIdAndStatus(tenantId, ExecutionStatus.SUCCEEDED);
        long deniedExecutions = executionRepository.countByTenantIdAndStatus(tenantId, ExecutionStatus.DENIED);
        long pendingApprovals = approvalRepository.countByTenantIdAndStatus(tenantId, ApprovalStatus.PENDING);
        long failedExecutions = executionRepository.countByTenantIdAndStatus(tenantId, ExecutionStatus.FAILED);
        long rejectedExecutions = executionRepository.countByTenantIdAndStatus(tenantId, ExecutionStatus.REJECTED);

        List<ToolDefinition> tools = toolRepository.findByTenantIdOrderByNameAsc(tenantId);
        long enabledTools = tools.stream().filter(ToolDefinition::isEnabled).count();
        long enabledPolicies = policyRepository.findByTenantIdAndEnabledTrueOrderByPriorityAscNameAsc(tenantId).size();

        List<DashboardSummaryResponse.ToolUsageItem> toolUsage = executionRepository.countUsageByTool(tenantId)
                .stream()
                .map(row -> new DashboardSummaryResponse.ToolUsageItem(
                        (String) row[0],
                        ((Number) row[1]).longValue()
                ))
                .toList();

        return new DashboardSummaryResponse(
                totalExecutions,
                succeededExecutions,
                deniedExecutions,
                pendingApprovals,
                failedExecutions,
                rejectedExecutions,
                enabledTools,
                tools.size(),
                enabledPolicies,
                toolUsage
        );
    }

    @Transactional(readOnly = true)
    public DashboardRecentActivityResponse getRecentActivity(UUID tenantId) {
        List<ExecutionResponse> recentExecutions = executionRepository
                .findByTenantIdOrderByCreatedAtDesc(tenantId, PageRequest.of(0, 8))
                .stream()
                .map(executionService::toResponse)
                .toList();

        List<AuditEventResponse> recentAudits = auditRepository
                .findByTenantIdOrderByCreatedAtDesc(tenantId, PageRequest.of(0, 10))
                .stream()
                .map(AuditEventResponse::from)
                .toList();

        return new DashboardRecentActivityResponse(recentExecutions, recentAudits);
    }
}
