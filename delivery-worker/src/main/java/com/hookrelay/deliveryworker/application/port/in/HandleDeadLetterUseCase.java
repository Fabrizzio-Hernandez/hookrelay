package com.hookrelay.deliveryworker.application.port.in;

import java.util.UUID;

public interface HandleDeadLetterUseCase {

    void markDeadLettered(UUID deliveryId, String reason);
}
