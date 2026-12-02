package com.hookrelay.eventapi.application.port.in;

import com.hookrelay.eventapi.domain.model.WebhookDelivery;

import java.util.UUID;

public interface ReplayDeliveryUseCase {

    WebhookDelivery replay(UUID deliveryId);
}
