package com.hookrelay.eventapi.domain.model;

import java.time.Instant;
import java.util.UUID;

public record DeliveryAttempt(
        UUID id,
        UUID deliveryId,
        int attemptNumber,
        long requestTimestamp,
        String signatureHeader,
        Integer httpStatus,
        String responseBodySnippet,
        String errorMessage,
        long durationMs,
        AttemptOutcome outcome,
        Instant attemptedAt
) {
}
