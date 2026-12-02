package com.hookrelay.deliveryworker.domain.model;

import java.util.UUID;

public record HttpDispatchRequest(
        UUID deliveryId,
        UUID eventId,
        String targetUrl,
        long timestampEpochSeconds,
        String signatureHeader,
        String rawPayload
) {
}
