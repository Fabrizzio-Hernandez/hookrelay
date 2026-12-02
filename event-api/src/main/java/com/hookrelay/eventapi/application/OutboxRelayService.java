package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.in.RelayOutboxUseCase;
import com.hookrelay.eventapi.application.port.out.EventPublisherPort;
import com.hookrelay.eventapi.application.port.out.OutboxEventRepositoryPort;
import com.hookrelay.eventapi.domain.model.OutboxEvent;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

public class OutboxRelayService implements RelayOutboxUseCase {

    private final OutboxEventRepositoryPort outboxRepository;
    private final EventPublisherPort eventPublisher;
    private final int batchSize;
    private final int maxRetries;
    private final Clock clock;

    public OutboxRelayService(
            OutboxEventRepositoryPort outboxRepository,
            EventPublisherPort eventPublisher,
            int batchSize,
            int maxRetries,
            Clock clock
    ) {
        this.outboxRepository = outboxRepository;
        this.eventPublisher = eventPublisher;
        this.batchSize = batchSize;
        this.maxRetries = maxRetries;
        this.clock = clock;
    }

    @Override
    public int relayPendingBatch() {
        List<OutboxEvent> batch = outboxRepository.lockNextPendingBatch(batchSize);
        int publishedCount = 0;

        for (OutboxEvent event : batch) {
            try {
                eventPublisher.publish(event.topic(), event.partitionKey(), event.payload());
                outboxRepository.save(event.markPublished(Instant.now(clock)));
                publishedCount++;
            } catch (RuntimeException ex) {
                outboxRepository.save(event.recordPublishFailure(maxRetries));
            }
        }
        return publishedCount;
    }
}
