package com.hookrelay.eventapi.application.port.out;

import com.hookrelay.eventapi.domain.model.OutboxEvent;

import java.util.List;

public interface OutboxEventRepositoryPort {

    OutboxEvent save(OutboxEvent outboxEvent);

    List<OutboxEvent> lockNextPendingBatch(int batchSize);
}
