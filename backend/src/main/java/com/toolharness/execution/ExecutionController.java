package com.toolharness.execution;

import com.toolharness.audit.AuditEventResponse;
import com.toolharness.audit.AuditService;
import com.toolharness.execution.dto.ExecutionResponse;
import com.toolharness.policy.PolicyDecisionType;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.security.SecurityUtils;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/executions")
public class ExecutionController {

    private final ExecutionService executionService;
    private final AuditService auditService;

    public ExecutionController(ExecutionService executionService, AuditService auditService) {
        this.executionService = executionService;
        this.auditService = auditService;
    }

    @GetMapping
    public Page<ExecutionResponse> listExecutions(
            @RequestParam(required = false) ExecutionStatus status,
            @RequestParam(required = false) PolicyDecisionType decision,
            @RequestParam(required = false) String toolName,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        int boundedSize = Math.min(Math.max(size, 1), 100);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        return executionService.searchExecutions(user.tenantId(), status, decision, toolName, search, pageable);
    }

    @GetMapping("/{id}")
    public ExecutionResponse getExecution(@PathVariable UUID id) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return executionService.getExecution(user.tenantId(), id);
    }

    @GetMapping("/{id}/events")
    public List<AuditEventResponse> getExecutionEvents(@PathVariable UUID id) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        // Verify execution belongs to tenant before returning events
        executionService.getExecution(user.tenantId(), id);
        return auditService.findByExecution(user.tenantId(), id);
    }
}
