package com.toolharness.dashboard.dto;

import java.util.List;

public record DashboardSummaryResponse(
        long totalExecutions,
        long succeededExecutions,
        long deniedExecutions,
        long pendingApprovals,
        long failedExecutions,
        long rejectedExecutions,
        long enabledTools,
        long totalTools,
        long enabledPolicies,
        List<ToolUsageItem> toolUsage
) {
    public record ToolUsageItem(String toolName, long executionCount) {}
}
