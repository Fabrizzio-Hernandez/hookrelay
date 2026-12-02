package com.hookrelay.eventapi.domain.model;

import com.hookrelay.eventapi.domain.exception.DomainValidationException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record WebhookEvent(
        UUID id,
        String idempotencyKey,
        String eventType,
        String payload,
        Instant createdAt
) {

    public WebhookEvent {
        Objects.requireNonNull(id, "id is required");
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new DomainValidationException("Idempotency-Key must not be blank");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new DomainValidationException("eventType must not be blank");
        }
        if (payload == null || payload.isBlank()) {
            throw new DomainValidationException("payload must not be blank");
        }
        Objects.requireNonNull(createdAt, "createdAt is required");
    }

    public boolean matchesPayload(String candidateEventType, String candidatePayload) {
        return this.eventType.equals(candidateEventType) && this.payload.equals(candidatePayload);
    }
}
