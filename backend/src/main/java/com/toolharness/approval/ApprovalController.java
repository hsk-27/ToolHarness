package com.toolharness.approval;

import com.toolharness.approval.dto.ApprovalDecisionRequest;
import com.toolharness.approval.dto.ApprovalResponse;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.security.SecurityUtils;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {

    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    @GetMapping
    public Page<ApprovalResponse> listApprovals(
            @RequestParam(required = false) ApprovalStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        int boundedSize = Math.min(Math.max(size, 1), 100);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        return approvalService.listApprovals(user.tenantId(), status, pageable);
    }

    @GetMapping("/{id}")
    public ApprovalResponse getApproval(@PathVariable UUID id) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return approvalService.getApproval(user.tenantId(), id);
    }

    @PostMapping("/{id}/approve")
    public ApprovalResponse approve(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ApprovalDecisionRequest request
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return approvalService.approve(user, id, request != null ? request.comment() : null);
    }

    @PostMapping("/{id}/reject")
    public ApprovalResponse reject(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ApprovalDecisionRequest request
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return approvalService.reject(user, id, request != null ? request.comment() : null);
    }
}
