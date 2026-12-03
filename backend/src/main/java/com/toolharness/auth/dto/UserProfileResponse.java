package com.toolharness.auth.dto;

import com.toolharness.security.AuthenticatedUser;
import com.toolharness.user.Role;
import com.toolharness.user.User;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        UUID tenantId,
        String tenantSlug,
        String tenantName,
        String username,
        String email,
        String fullName,
        Role role,
        boolean canApprove,
        boolean hasApprovalAuthority
) {
    public static UserProfileResponse from(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getTenant().getId(),
                user.getTenant().getSlug(),
                user.getTenant().getName(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.isCanApprove(),
                user.hasApprovalAuthority()
        );
    }

    public static UserProfileResponse from(AuthenticatedUser user) {
        return new UserProfileResponse(
                user.userId(),
                user.tenantId(),
                user.tenantSlug(),
                user.tenantName(),
                user.username(),
                user.email(),
                user.fullName(),
                user.role(),
                user.canApprove(),
                user.hasApprovalAuthority()
        );
    }
}
