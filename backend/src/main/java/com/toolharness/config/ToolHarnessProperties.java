package com.toolharness.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "toolharness")
public record ToolHarnessProperties(
        Jwt jwt,
        Cors cors,
        Ai ai,
        Seed seed
) {
    public record Jwt(String secret, long expirationMs) {}

    public record Cors(List<String> allowedOrigins) {}

    public record Ai(
            String mode,
            String apiKey,
            String baseUrl,
            String model,
            int timeoutMs,
            int maxToolRounds
    ) {}

    public record Seed(boolean enabled) {}
}
