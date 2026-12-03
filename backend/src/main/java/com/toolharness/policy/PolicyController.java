package com.toolharness.policy;

import com.toolharness.policy.dto.CreatePolicyRequest;
import com.toolharness.policy.dto.PolicyResponse;
import com.toolharness.policy.dto.UpdatePolicyRequest;
import com.toolharness.policy.dto.UpdatePolicyStatusRequest;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.security.SecurityUtils;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/policies")
public class PolicyController {

    private final PolicyManagementService policyManagementService;

    public PolicyController(PolicyManagementService policyManagementService) {
        this.policyManagementService = policyManagementService;
    }

    @GetMapping
    public List<PolicyResponse> listPolicies() {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return policyManagementService.listPolicies(user.tenantId());
    }

    @GetMapping("/{id}")
    public PolicyResponse getPolicy(@PathVariable UUID id) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return policyManagementService.getPolicy(user.tenantId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public PolicyResponse createPolicy(@Valid @RequestBody CreatePolicyRequest request) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return policyManagementService.createPolicy(user, request);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public PolicyResponse updatePolicy(
            @PathVariable UUID id,
            @Valid @RequestBody UpdatePolicyRequest request
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return policyManagementService.updatePolicy(user, id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public PolicyResponse updatePolicyStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdatePolicyStatusRequest request
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return policyManagementService.updatePolicyStatus(user, id, request.enabled());
    }
}
