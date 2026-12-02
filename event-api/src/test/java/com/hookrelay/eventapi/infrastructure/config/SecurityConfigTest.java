package com.hookrelay.eventapi.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityConfigTest {

    private final SecurityConfig securityConfig = new SecurityConfig();

    @Test
    void corsDefaultsToLocalhost4200WhenConfiguredOriginsAreEmpty() {
        CorsConfigurationSource source = securityConfig.corsConfigurationSource(propertiesWithOrigins(List.of()));

        CorsConfiguration config = source.getCorsConfiguration(new MockHttpServletRequest("GET", "/api/v1/deliveries"));

        assertThat(config).isNotNull();
        assertThat(config.getAllowedOrigins()).containsExactly("http://localhost:4200");
        assertThat(config.getAllowedMethods()).contains("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
        assertThat(config.getAllowCredentials()).isTrue();
        assertThat(config.getExposedHeaders()).contains("Location");
    }

    @Test
    void corsUsesTrimmedConfiguredOriginsFromProperties() {
        CorsConfigurationSource source = securityConfig.corsConfigurationSource(
                propertiesWithOrigins(List.of(" http://localhost:4200 ", "https://hookrelay.example.com", "  ")));

        CorsConfiguration config = source.getCorsConfiguration(new MockHttpServletRequest("OPTIONS", "/api/v1/sandbox/bootstrap"));

        assertThat(config).isNotNull();
        assertThat(config.getAllowedOrigins()).containsExactly(
                "http://localhost:4200",
                "https://hookrelay.example.com"
        );
    }

    private static HookRelayProperties propertiesWithOrigins(List<String> origins) {
        return new HookRelayProperties(
                new HookRelayProperties.KafkaProperties("webhooks.deliveries"),
                new HookRelayProperties.OutboxProperties(1000L, 50, 10, false),
                new HookRelayProperties.DeliveryProperties(5),
                new HookRelayProperties.SandboxProperties("http://localhost:8080", 50),
                new HookRelayProperties.SecurityProperties(
                        "api-key",
                        "hookrelay-dev-jwt-secret-key-must-be-at-least-32-bytes-long",
                        3600L,
                        "admin",
                        "hookrelay",
                        origins
                )
        );
    }
}
