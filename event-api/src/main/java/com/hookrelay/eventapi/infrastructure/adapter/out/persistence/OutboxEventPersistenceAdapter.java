package com.hookrelay.eventapi.infrastructure.adapter.out.persistence;

import com.hookrelay.eventapi.application.port.out.OutboxEventRepositoryPort;
import com.hookrelay.eventapi.domain.model.OutboxEvent;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.OutboxEventEntity;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository.OutboxEventJpaRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OutboxEventPersistenceAdapter implements OutboxEventRepositoryPort {

    private final OutboxEventJpaRepository jpaRepository;

    public OutboxEventPersistenceAdapter(OutboxEventJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public OutboxEvent save(OutboxEvent event) {
        OutboxEventEntity entity = jpaRepository.findById(event.id())
                .map(existing -> {
                    existing.setStatus(event.status());
                    existing.setRetryCount(event.retryCount());
                    existing.setPublishedAt(event.publishedAt());
                    return existing;
                })
                .orElseGet(() -> new OutboxEventEntity(
                        event.id(),
                        event.aggregateType(),
                        event.aggregateId(),
                        event.topic(),
                        event.partitionKey(),
                        event.payload(),
                        event.status(),
                        event.retryCount(),
                        event.createdAt(),
                        event.publishedAt()
                ));
        return toDomain(jpaRepository.saveAndFlush(entity));
    }

    @Override
    public List<OutboxEvent> lockNextPendingBatch(int batchSize) {
        return jpaRepository.lockNextPendingBatch(batchSize).stream()
                .map(this::toDomain)
                .toList();
    }

    private OutboxEvent toDomain(OutboxEventEntity e) {
        return new OutboxEvent(
                e.getId(),
                e.getAggregateType(),
                e.getAggregateId(),
                e.getTopic(),
                e.getPartitionKey(),
                e.getPayload(),
                e.getStatus(),
                e.getRetryCount(),
                e.getCreatedAt(),
                e.getPublishedAt()
        );
    }
}
