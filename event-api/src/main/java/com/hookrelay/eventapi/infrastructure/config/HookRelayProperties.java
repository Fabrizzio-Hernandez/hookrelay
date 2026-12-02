package com.hookrelay.eventapi.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "hookrelay")
public record HookRelayProperties(
        KafkaProperties kafka,
        OutboxProperties outbox,
        DeliveryProperties delivery,
        SandboxProperties sandbox,
        SecurityProperties security
) {

    public record KafkaProperties(String deliveriesTopic) {
    }

    public record OutboxProperties(
            long pollIntervalMs,
            int batchSize,
            int maxRetries,
            boolean schedulerEnabled
    ) {
    }

    public record DeliveryProperties(int defaultMaxAttempts) {
    }

    public record SandboxProperties(
            String baseUrl,
            int maxStoredRequests
    ) {
        public String receiveUrl() {
            String normalized = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
            return normalized + "/api/v1/sandbox/receive";
        }
    }

    public record SecurityProperties(
            String apiKey,
            String jwtSecret,
            long jwtExpirationSeconds,
            String adminUsername,
            String adminPassword,
            List<String> corsAllowedOrigins
    ) {
    }
}
