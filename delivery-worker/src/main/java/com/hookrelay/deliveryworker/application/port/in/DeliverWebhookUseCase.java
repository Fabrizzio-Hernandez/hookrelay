package com.hookrelay.deliveryworker.application.port.in;

import java.util.UUID;

public interface DeliverWebhookUseCase {

    void deliver(UUID deliveryId);
}
