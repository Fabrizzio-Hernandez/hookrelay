package com.hookrelay.deliveryworker.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "hookrelay")
public record WorkerProperties(
        KafkaProperties kafka,
        HttpProperties http,
        RetryProperties retry
) {

    public record KafkaProperties(String deliveriesTopic) {
    }

    public record HttpProperties(
            long connectTimeoutMs,
            long readTimeoutMs,
            int maxResponseSnippetChars
    ) {
    }

    public record RetryProperties(
            int maxAttempts,
            long initialDelayMs,
            double multiplier,
            long maxDelayMs
    ) {
    }
}
