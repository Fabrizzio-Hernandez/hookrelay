package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.in.ReplayDeliveryUseCase;
import com.hookrelay.eventapi.application.port.out.OutboxEventRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookDeliveryRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.domain.exception.InvalidDeliveryStateException;
import com.hookrelay.eventapi.domain.exception.ResourceNotFoundException;
import com.hookrelay.eventapi.domain.model.OutboxEvent;
import com.hookrelay.eventapi.domain.model.WebhookDelivery;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

public class ReplayDeliveryService implements ReplayDeliveryUseCase {

    private final WebhookDeliveryRepositoryPort deliveryRepository;
    private final WebhookEndpointRepositoryPort endpointRepository;
    private final OutboxEventRepositoryPort outboxRepository;
    private final String deliveriesTopic;
    private final int replayRetryBudget;
    private final Clock clock;

    public ReplayDeliveryService(
            WebhookDeliveryRepositoryPort deliveryRepository,
            WebhookEndpointRepositoryPort endpointRepository,
            OutboxEventRepositoryPort outboxRepository,
            String deliveriesTopic,
            int replayRetryBudget,
            Clock clock
    ) {
        this.deliveryRepository = deliveryRepository;
        this.endpointRepository = endpointRepository;
        this.outboxRepository = outboxRepository;
        this.deliveriesTopic = deliveriesTopic;
        this.replayRetryBudget = replayRetryBudget;
        this.clock = clock;
    }

    @Override
    public WebhookDelivery replay(UUID deliveryId) {
        WebhookDelivery existing = deliveryRepository.findById(deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook delivery not found: " + deliveryId));

        Instant now = Instant.now(clock);
        WebhookDelivery replayed = existing.prepareForReplay(now, replayRetryBudget);

        WebhookEndpoint endpoint = endpointRepository.findActiveById(existing.endpointId())
                .orElseThrow(() -> new InvalidDeliveryStateException(
                        "Cannot replay delivery because endpoint " + existing.endpointId() + " was deleted"));

        WebhookDelivery saved = deliveryRepository.save(replayed);

        OutboxEvent outbox = OutboxEvent.pending(
                UUID.randomUUID(),
                IngestEventService.AGGREGATE_TYPE_DELIVERY,
                saved.id(),
                deliveriesTopic,
                endpoint.id().toString(),
                IngestEventService.deliveryMessageJson(saved.id(), saved.eventId(), endpoint.id(), true),
                now
        );
        outboxRepository.save(outbox);
        return saved;
    }
}
