package com.hookrelay.eventapi.infrastructure.adapter.out.messaging;

import com.hookrelay.eventapi.application.port.in.RelayOutboxUseCase;
import com.hookrelay.eventapi.infrastructure.config.HookRelayProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxRelayScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final RelayOutboxUseCase relayOutboxUseCase;
    private final HookRelayProperties properties;
    private final Counter publishedCounter;

    public OutboxRelayScheduler(
            RelayOutboxUseCase relayOutboxUseCase,
            HookRelayProperties properties,
            MeterRegistry meterRegistry
    ) {
        this.relayOutboxUseCase = relayOutboxUseCase;
        this.properties = properties;
        this.publishedCounter = Counter.builder("hookrelay.outbox.published")
                .description("Total number of outbox events published to Kafka")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${hookrelay.outbox.poll-interval-ms:1000}")
    public void pollAndPublish() {
        if (!properties.outbox().schedulerEnabled()) {
            return;
        }
        int published = relayOutboxUseCase.relayPendingBatch();
        if (published > 0) {
            publishedCounter.increment(published);
            log.debug("Relayed {} outbox events to Kafka", published);
        }
    }
}
