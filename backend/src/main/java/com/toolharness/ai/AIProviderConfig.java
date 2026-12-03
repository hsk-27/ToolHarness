package com.toolharness.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.config.ToolHarnessProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AIProviderConfig {

    private static final Logger log = LoggerFactory.getLogger(AIProviderConfig.class);

    @Bean
    public AIProvider aiProvider(ToolHarnessProperties properties, ObjectMapper objectMapper) {
        String mode = properties.ai().mode() != null ? properties.ai().mode().trim().toLowerCase() : "mock";
        String apiKey = properties.ai().apiKey();

        if ("openai".equals(mode)) {
            if (apiKey == null || apiKey.isBlank()) {
                log.warn("AI_PROVIDER_MODE is 'openai' but AI_PROVIDER_API_KEY is not configured. Falling back to deterministic mock provider.");
                return new DeterministicMockAIProvider(objectMapper);
            }
            log.info("Configured OpenAI-compatible AI provider using model '{}'", properties.ai().model());
            return new OpenAICompatibleAIProvider(properties, objectMapper);
        }

        log.info("Configured deterministic mock AI provider for local/test execution");
        return new DeterministicMockAIProvider(objectMapper);
    }
}
