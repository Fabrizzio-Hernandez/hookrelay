package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.in.IngestEventUseCase;
import com.hookrelay.eventapi.application.port.out.OutboxEventRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookDeliveryRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookEventRepositoryPort;
import com.hookrelay.eventapi.domain.exception.IdempotencyConflictException;
import com.hookrelay.eventapi.domain.model.OutboxEvent;
import com.hookrelay.eventapi.domain.model.WebhookDelivery;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.domain.model.WebhookEvent;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class IngestEventService implements IngestEventUseCase {

    static final String AGGREGATE_TYPE_DELIVERY = "WEBHOOK_DELIVERY";

    private final WebhookEventRepositoryPort eventRepository;
    private final WebhookEndpointRepositoryPort endpointRepository;
    private final WebhookDeliveryRepositoryPort deliveryRepository;
    private final OutboxEventRepositoryPort outboxRepository;
    private final String deliveriesTopic;
    private final int defaultMaxAttempts;
    private final Clock clock;

    public IngestEventService(
            WebhookEventRepositoryPort eventRepository,
            WebhookEndpointRepositoryPort endpointRepository,
            WebhookDeliveryRepositoryPort deliveryRepository,
            OutboxEventRepositoryPort outboxRepository,
            String deliveriesTopic,
            int defaultMaxAttempts,
            Clock clock
    ) {
        this.eventRepository = eventRepository;
        this.endpointRepository = endpointRepository;
        this.deliveryRepository = deliveryRepository;
        this.outboxRepository = outboxRepository;
        this.deliveriesTopic = deliveriesTopic;
        this.defaultMaxAttempts = defaultMaxAttempts;
        this.clock = clock;
    }

    @Override
    public IngestEventResult ingest(IngestEventCommand command) {
        Instant now = Instant.now(clock);
        WebhookEvent candidate = new WebhookEvent(
                UUID.randomUUID(),
                command.idempotencyKey() != null ? command.idempotencyKey().trim() : null,
                command.eventType() != null ? command.eventType().trim() : null,
                command.rawPayload(),
                now
        );

        Optional<WebhookEvent> existingOpt = eventRepository.findByIdempotencyKey(candidate.idempotencyKey());
        if (existingOpt.isPresent()) {
            WebhookEvent existing = existingOpt.get();
            if (!existing.matchesPayload(candidate.eventType(), candidate.payload())) {
                throw new IdempotencyConflictException(
                        "Idempotency-Key '" + candidate.idempotencyKey() + "' was already used with a different payload");
            }
            int existingDeliveries = deliveryRepository.countByEventId(existing.id());
            return new IngestEventResult(
                    existing.id(),
                    existing.idempotencyKey(),
                    existing.eventType(),
                    existingDeliveries,
                    true
            );
        }

        WebhookEvent savedEvent = eventRepository.save(candidate);
        List<WebhookEndpoint> matchingEndpoints = endpointRepository.findAllEnabledActive().stream()
                .filter(endpoint -> endpoint.matchesEventType(savedEvent.eventType()))
                .toList();

        for (WebhookEndpoint endpoint : matchingEndpoints) {
            WebhookDelivery delivery = WebhookDelivery.createPending(
                    UUID.randomUUID(),
                    savedEvent.id(),
                    endpoint.id(),
                    defaultMaxAttempts,
                    now
            );
            deliveryRepository.save(delivery);

            OutboxEvent outbox = OutboxEvent.pending(
                    UUID.randomUUID(),
                    AGGREGATE_TYPE_DELIVERY,
                    delivery.id(),
                    deliveriesTopic,
                    endpoint.id().toString(),
                    deliveryMessageJson(delivery.id(), savedEvent.id(), endpoint.id(), false),
                    now
            );
            outboxRepository.save(outbox);
        }

        return new IngestEventResult(
                savedEvent.id(),
                savedEvent.idempotencyKey(),
                savedEvent.eventType(),
                matchingEndpoints.size(),
                false
        );
    }

    static String deliveryMessageJson(UUID deliveryId, UUID eventId, UUID endpointId, boolean replay) {
        return "{\"deliveryId\":\"" + deliveryId
                + "\",\"eventId\":\"" + eventId
                + "\",\"endpointId\":\"" + endpointId
                + "\",\"replay\":" + replay + "}";
    }
}
