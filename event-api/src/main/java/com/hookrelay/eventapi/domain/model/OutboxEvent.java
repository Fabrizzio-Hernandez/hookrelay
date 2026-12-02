package com.hookrelay.eventapi.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record OutboxEvent(
        UUID id,
        String aggregateType,
        UUID aggregateId,
        String topic,
        String partitionKey,
        String payload,
        OutboxStatus status,
        int retryCount,
        Instant createdAt,
        Instant publishedAt
) {

    public OutboxEvent {
        Objects.requireNonNull(id, "id is required");
        Objects.requireNonNull(aggregateType, "aggregateType is required");
        Objects.requireNonNull(aggregateId, "aggregateId is required");
        Objects.requireNonNull(topic, "topic is required");
        Objects.requireNonNull(partitionKey, "partitionKey is required");
        Objects.requireNonNull(payload, "payload is required");
        Objects.requireNonNull(status, "status is required");
        Objects.requireNonNull(createdAt, "createdAt is required");
    }

    public static OutboxEvent pending(
            UUID id,
            String aggregateType,
            UUID aggregateId,
            String topic,
            String partitionKey,
            String payload,
            Instant now
    ) {
        return new OutboxEvent(
                id,
                aggregateType,
                aggregateId,
                topic,
                partitionKey,
                payload,
                OutboxStatus.PENDING,
                0,
                now,
                null
        );
    }

    public OutboxEvent markPublished(Instant now) {
        return new OutboxEvent(
                this.id,
                this.aggregateType,
                this.aggregateId,
                this.topic,
                this.partitionKey,
                this.payload,
                OutboxStatus.PUBLISHED,
                this.retryCount,
                this.createdAt,
                now
        );
    }

    public OutboxEvent recordPublishFailure(int maxRetries) {
        int nextRetries = this.retryCount + 1;
        OutboxStatus nextStatus = nextRetries >= maxRetries ? OutboxStatus.FAILED : OutboxStatus.PENDING;
        return new OutboxEvent(
                this.id,
                this.aggregateType,
                this.aggregateId,
                this.topic,
                this.partitionKey,
                this.payload,
                nextStatus,
                nextRetries,
                this.createdAt,
                this.publishedAt
        );
    }
}
