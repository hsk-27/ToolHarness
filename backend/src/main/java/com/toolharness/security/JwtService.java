package com.toolharness.security;

import com.toolharness.config.ToolHarnessProperties;
import com.toolharness.user.Role;
import com.toolharness.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(ToolHarnessProperties properties) {
        String secret = properties.jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT secret must be at least 32 bytes long");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = properties.jwt().expirationMs();
    }

    public String generateToken(User user) {
        long nowMillis = System.currentTimeMillis();
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("tenantId", user.getTenant().getId().toString())
                .claim("tenantSlug", user.getTenant().getSlug())
                .claim("tenantName", user.getTenant().getName())
                .claim("username", user.getUsername())
                .claim("email", user.getEmail())
                .claim("fullName", user.getFullName())
                .claim("role", user.getRole().name())
                .claim("canApprove", user.isCanApprove())
                .issuedAt(new Date(nowMillis))
                .expiration(new Date(nowMillis + expirationMs))
                .signWith(signingKey)
                .compact();
    }

    public JwtClaims parseAndValidate(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        return new JwtClaims(
                UUID.fromString(claims.getSubject()),
                UUID.fromString(claims.get("tenantId", String.class)),
                claims.get("tenantSlug", String.class),
                claims.get("tenantName", String.class),
                claims.get("username", String.class),
                claims.get("email", String.class),
                claims.get("fullName", String.class),
                Role.valueOf(claims.get("role", String.class)),
                Boolean.TRUE.equals(claims.get("canApprove", Boolean.class))
        );
    }

    public boolean isValid(String token) {
        try {
            parseAndValidate(token);
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public record JwtClaims(
            UUID userId,
            UUID tenantId,
            String tenantSlug,
            String tenantName,
            String username,
            String email,
            String fullName,
            Role role,
            boolean canApprove
    ) {}
}
