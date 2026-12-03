package com.toolharness.dashboard.dto;

import com.toolharness.audit.AuditEventResponse;
import com.toolharness.execution.dto.ExecutionResponse;
import java.util.List;

public record DashboardRecentActivityResponse(
        List<ExecutionResponse> recentExecutions,
        List<AuditEventResponse> recentAuditEvents
) {
}
