package com.hookrelay.deliveryworker.application;

import com.hookrelay.deliveryworker.application.port.in.HandleDeadLetterUseCase;
import com.hookrelay.deliveryworker.application.port.out.DeliveryMetricsPort;
import com.hookrelay.deliveryworker.application.port.out.DeliveryStorePort;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

public class HandleDeadLetterService implements HandleDeadLetterUseCase {

    private final DeliveryStorePort deliveryStore;
    private final DeliveryMetricsPort metrics;
    private final Clock clock;

    public HandleDeadLetterService(
            DeliveryStorePort deliveryStore,
            DeliveryMetricsPort metrics,
            Clock clock
    ) {
        this.deliveryStore = deliveryStore;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Override
    public void markDeadLettered(UUID deliveryId, String reason) {
        boolean transitioned = deliveryStore.markDeadLetteredIfNotTerminal(
                deliveryId,
                reason != null ? reason : "Retries exhausted",
                Instant.now(clock)
        );
        if (transitioned) {
            metrics.recordDeadLettered();
        }
    }
}
