package com.hookrelay.deliveryworker.infrastructure.adapter.out.metrics;

import com.hookrelay.deliveryworker.application.port.out.DeliveryMetricsPort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class MicrometerDeliveryMetricsAdapter implements DeliveryMetricsPort {

    private final Counter succeededCounter;
    private final Counter failedPermanentCounter;
    private final Counter retriedCounter;
    private final Counter dltCounter;
    private final Timer deliveryDurationTimer;

    public MicrometerDeliveryMetricsAdapter(MeterRegistry registry) {
        this.succeededCounter = Counter.builder("hookrelay.deliveries.succeeded")
                .description("Webhooks delivered successfully with HTTP 2xx")
                .register(registry);
        this.failedPermanentCounter = Counter.builder("hookrelay.deliveries.failed_permanent")
                .description("Webhooks permanently failed without retry")
                .register(registry);
        this.retriedCounter = Counter.builder("hookrelay.deliveries.retried")
                .description("Webhook attempts scheduled for retry")
                .register(registry);
        this.dltCounter = Counter.builder("hookrelay.deliveries.dlt")
                .description("Webhooks moved to Dead Letter Topic after exhausting retries")
                .register(registry);
        this.deliveryDurationTimer = Timer.builder("hookrelay.deliveries.duration")
                .description("HTTP dispatch latency for webhook delivery attempts")
                .register(registry);
    }

    @Override
    public void recordSucceeded(long durationMs) {
        succeededCounter.increment();
        deliveryDurationTimer.record(durationMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public void recordFailedPermanent(long durationMs) {
        failedPermanentCounter.increment();
        deliveryDurationTimer.record(durationMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public void recordRetried(long durationMs) {
        retriedCounter.increment();
        deliveryDurationTimer.record(durationMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public void recordDeadLettered() {
        dltCounter.increment();
    }
}
