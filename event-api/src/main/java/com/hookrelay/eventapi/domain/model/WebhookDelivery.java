package com.hookrelay.eventapi.domain.model;

import com.hookrelay.eventapi.domain.exception.InvalidDeliveryStateException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record WebhookDelivery(
        UUID id,
        UUID eventId,
        UUID endpointId,
        DeliveryStatus status,
        int attemptCount,
        int maxAttempts,
        Integer lastHttpStatus,
        String lastError,
        Instant nextAttemptAt,
        long version,
        Instant createdAt,
        Instant updatedAt
) {

    public WebhookDelivery {
        Objects.requireNonNull(id, "id is required");
        Objects.requireNonNull(eventId, "eventId is required");
        Objects.requireNonNull(endpointId, "endpointId is required");
        Objects.requireNonNull(status, "status is required");
        Objects.requireNonNull(createdAt, "createdAt is required");
        Objects.requireNonNull(updatedAt, "updatedAt is required");
    }

    public static WebhookDelivery createPending(
            UUID id,
            UUID eventId,
            UUID endpointId,
            int maxAttempts,
            Instant now
    ) {
        return new WebhookDelivery(
                id,
                eventId,
                endpointId,
                DeliveryStatus.PENDING,
                0,
                maxAttempts,
                null,
                null,
                null,
                0L,
                now,
                now
        );
    }

    /**
     * Prepares a delivery for manual replay while keeping attemptCount monotonic
     * so delivery_attempts.attempt_number continues incrementing without overwriting history.
     */
    public WebhookDelivery prepareForReplay(Instant now, int replayBudget) {
        if (this.status == DeliveryStatus.PENDING || this.status == DeliveryStatus.IN_PROGRESS) {
            throw new InvalidDeliveryStateException(
                    "Cannot replay delivery " + this.id + " while in status " + this.status);
        }
        int newMaxAttempts = Math.max(this.maxAttempts, this.attemptCount + replayBudget);
        return new WebhookDelivery(
                this.id,
                this.eventId,
                this.endpointId,
                DeliveryStatus.PENDING,
                this.attemptCount,
                newMaxAttempts,
                this.lastHttpStatus,
                null,
                null,
                this.version,
                this.createdAt,
                now
        );
    }
}
