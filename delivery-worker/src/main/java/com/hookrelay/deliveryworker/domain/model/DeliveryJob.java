package com.hookrelay.deliveryworker.domain.model;

import java.util.UUID;

public record DeliveryJob(
        UUID deliveryId,
        UUID eventId,
        UUID endpointId,
        String targetUrl,
        String signingSecret,
        String rawPayload,
        DeliveryStatus status,
        int attemptCount,
        int maxAttempts,
        boolean endpointEnabled,
        boolean endpointDeleted
) {

    public boolean isAlreadyTerminal() {
        return status == DeliveryStatus.SUCCEEDED || status == DeliveryStatus.FAILED_PERMANENT;
    }

    public boolean isEndpointDeliverable() {
        return endpointEnabled && !endpointDeleted;
    }
}
