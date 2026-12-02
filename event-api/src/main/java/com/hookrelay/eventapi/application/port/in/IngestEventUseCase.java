package com.hookrelay.eventapi.application.port.in;

import java.util.UUID;

public interface IngestEventUseCase {

    IngestEventResult ingest(IngestEventCommand command);

    record IngestEventCommand(String idempotencyKey, String eventType, String rawPayload) {
    }

    record IngestEventResult(
            UUID eventId,
            String idempotencyKey,
            String eventType,
            int deliveriesCreated,
            boolean idempotentReplay
    ) {
    }
}
