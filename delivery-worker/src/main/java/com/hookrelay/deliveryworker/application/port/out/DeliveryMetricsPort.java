package com.hookrelay.deliveryworker.application.port.out;

public interface DeliveryMetricsPort {

    void recordSucceeded(long durationMs);

    void recordFailedPermanent(long durationMs);

    void recordRetried(long durationMs);

    void recordDeadLettered();
}
