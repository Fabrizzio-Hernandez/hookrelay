package com.hookrelay.eventapi.domain.model;

import com.hookrelay.eventapi.domain.exception.DomainValidationException;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record WebhookEndpoint(
        UUID id,
        String name,
        String targetUrl,
        String signingSecret,
        Set<String> eventTypes,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt
) {

    public WebhookEndpoint {
        Objects.requireNonNull(id, "id is required");
        if (name == null || name.isBlank()) {
            throw new DomainValidationException("Endpoint name must not be blank");
        }
        validateTargetUrl(targetUrl);
        if (signingSecret == null || signingSecret.isBlank()) {
            throw new DomainValidationException("Signing secret must not be blank");
        }
        Objects.requireNonNull(createdAt, "createdAt is required");
        Objects.requireNonNull(updatedAt, "updatedAt is required");
        eventTypes = normalizeEventTypes(eventTypes);
    }

    public static WebhookEndpoint create(
            UUID id,
            String name,
            String targetUrl,
            String signingSecret,
            Set<String> eventTypes,
            Instant now
    ) {
        return new WebhookEndpoint(
                id,
                name.trim(),
                targetUrl.trim(),
                signingSecret,
                eventTypes,
                true,
                now,
                now,
                null
        );
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public boolean isActive() {
        return enabled && !isDeleted();
    }

    public boolean matchesEventType(String eventType) {
        if (!isActive() || eventType == null || eventType.isBlank()) {
            return false;
        }
        return eventTypes.contains("*") || eventTypes.contains(eventType);
    }

    public WebhookEndpoint update(
            String newName,
            String newTargetUrl,
            Set<String> newEventTypes,
            Boolean newEnabled,
            Instant now
    ) {
        return new WebhookEndpoint(
                this.id,
                newName != null ? newName.trim() : this.name,
                newTargetUrl != null ? newTargetUrl.trim() : this.targetUrl,
                this.signingSecret,
                newEventTypes != null ? newEventTypes : this.eventTypes,
                newEnabled != null ? newEnabled : this.enabled,
                this.createdAt,
                now,
                this.deletedAt
        );
    }

    public WebhookEndpoint rotateSecret(String newSecret, Instant now) {
        return new WebhookEndpoint(
                this.id,
                this.name,
                this.targetUrl,
                newSecret,
                this.eventTypes,
                this.enabled,
                this.createdAt,
                now,
                this.deletedAt
        );
    }

    public WebhookEndpoint markDeleted(Instant now) {
        return new WebhookEndpoint(
                this.id,
                this.name,
                this.targetUrl,
                this.signingSecret,
                this.eventTypes,
                false,
                this.createdAt,
                now,
                now
        );
    }

    private static void validateTargetUrl(String targetUrl) {
        if (targetUrl == null || targetUrl.isBlank()) {
            throw new DomainValidationException("Target URL must not be blank");
        }
        try {
            URI uri = URI.create(targetUrl.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || uri.getHost() == null || uri.getHost().isBlank()) {
                throw new DomainValidationException("Target URL must be a valid http or https URL");
            }
        } catch (IllegalArgumentException ex) {
            throw new DomainValidationException("Target URL is malformed: " + ex.getMessage());
        }
    }

    private static Set<String> normalizeEventTypes(Set<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Set.of("*");
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String item : raw) {
            if (item != null && !item.isBlank()) {
                cleaned.add(item.trim());
            }
        }
        return cleaned.isEmpty() ? Set.of("*") : Set.copyOf(cleaned);
    }
}
