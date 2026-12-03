package com.toolharness.auth;

import com.toolharness.auth.dto.AuthResponse;
import com.toolharness.auth.dto.LoginRequest;
import com.toolharness.auth.dto.UserProfileResponse;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/me")
    public UserProfileResponse me() {
        AuthenticatedUser current = SecurityUtils.requireCurrentUser();
        return UserProfileResponse.from(current);
    }
}
