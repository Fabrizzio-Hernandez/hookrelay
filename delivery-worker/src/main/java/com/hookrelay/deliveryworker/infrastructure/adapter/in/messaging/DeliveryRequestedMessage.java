package com.hookrelay.deliveryworker.infrastructure.adapter.in.messaging;

import java.util.UUID;

public record DeliveryRequestedMessage(
        UUID deliveryId,
        UUID eventId,
        UUID endpointId,
        boolean replay
) {
}
