package com.toolharness.dashboard;

import com.toolharness.dashboard.dto.DashboardRecentActivityResponse;
import com.toolharness.dashboard.dto.DashboardSummaryResponse;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.security.SecurityUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    public DashboardSummaryResponse summary() {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return dashboardService.getSummary(user.tenantId());
    }

    @GetMapping("/recent-activity")
    public DashboardRecentActivityResponse recentActivity() {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return dashboardService.getRecentActivity(user.tenantId());
    }
}
