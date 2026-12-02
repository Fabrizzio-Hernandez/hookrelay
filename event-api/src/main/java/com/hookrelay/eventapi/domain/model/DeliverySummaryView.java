package com.hookrelay.eventapi.domain.model;

import java.time.Instant;
import java.util.UUID;

public record DeliverySummaryView(
        UUID id,
        UUID eventId,
        String eventType,
        UUID endpointId,
        String endpointName,
        String endpointTargetUrl,
        DeliveryStatus status,
        int attemptCount,
        int maxAttempts,
        Integer lastHttpStatus,
        String lastError,
        Instant nextAttemptAt,
        Instant createdAt,
        Instant updatedAt
) {
}
