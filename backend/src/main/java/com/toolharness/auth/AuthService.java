package com.toolharness.auth;

import com.toolharness.audit.AuditEventType;
import com.toolharness.audit.AuditService;
import com.toolharness.auth.dto.AuthResponse;
import com.toolharness.auth.dto.LoginRequest;
import com.toolharness.auth.dto.UserProfileResponse;
import com.toolharness.exception.ToolHarnessException;
import com.toolharness.security.JwtService;
import com.toolharness.user.User;
import com.toolharness.user.UserRepository;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    public AuthResponse login(LoginRequest request) {
        String identifier = request.email().trim();
        Optional<User> userOpt;
        if (request.tenantSlug() != null && !request.tenantSlug().isBlank() && !identifier.contains("@")) {
            userOpt = userRepository.findByTenantSlugAndUsernameWithTenant(request.tenantSlug().trim(), identifier);
        } else {
            userOpt = userRepository.findByEmailWithTenant(identifier);
        }

        if (userOpt.isEmpty()) {
            auditService.recordInNewTransaction(
                    null, null, identifier, AuditEventType.AUTH_FAILURE,
                    null, null, null, null, null,
                    "Authentication failed: unknown user identifier",
                    Map.of("reason", "UNKNOWN_USER")
            );
            throw new ToolHarnessException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }

        User user = userOpt.get();
        if (!user.isActive() || !user.getTenant().isActive()) {
            auditService.recordInNewTransaction(
                    user.getTenantId(), user.getId(), user.getEmail(), AuditEventType.AUTH_FAILURE,
                    null, null, null, null, null,
                    "Authentication failed: account or tenant is inactive",
                    Map.of("reason", "INACTIVE_ACCOUNT")
            );
            throw new ToolHarnessException(HttpStatus.UNAUTHORIZED, "ACCOUNT_INACTIVE", "Account or tenant is inactive");
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            auditService.recordInNewTransaction(
                    user.getTenantId(), user.getId(), user.getEmail(), AuditEventType.AUTH_FAILURE,
                    null, null, null, null, null,
                    "Authentication failed: invalid password",
                    Map.of("reason", "BAD_PASSWORD")
            );
            throw new ToolHarnessException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }

        String token = jwtService.generateToken(user);
        auditService.recordInNewTransaction(
                user.getTenantId(), user.getId(), user.getEmail(), AuditEventType.USER_LOGIN,
                null, null, null, null, null,
                "User authenticated successfully",
                Map.of("role", user.getRole().name(), "tenantSlug", user.getTenant().getSlug())
        );

        return new AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationMs(),
                UserProfileResponse.from(user)
        );
    }
}
