package com.toolharness.security;

import com.toolharness.user.Role;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public record AuthenticatedUser(
        UUID userId,
        UUID tenantId,
        String tenantSlug,
        String tenantName,
        String username,
        String email,
        String fullName,
        Role role,
        boolean canApprove,
        boolean active
) implements UserDetails {

    public boolean hasApprovalAuthority() {
        return role == Role.APPROVER || role == Role.ADMIN || (role == Role.OPERATOR && canApprove);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return active;
    }

    @Override
    public boolean isAccountNonLocked() {
        return active;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return active;
    }

    @Override
    public boolean isEnabled() {
        return active;
    }
}
