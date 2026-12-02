package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventCommand;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventResult;
import com.hookrelay.eventapi.application.port.out.OutboxEventRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookDeliveryRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookEventRepositoryPort;
import com.hookrelay.eventapi.domain.exception.IdempotencyConflictException;
import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.OutboxEvent;
import com.hookrelay.eventapi.domain.model.OutboxStatus;
import com.hookrelay.eventapi.domain.model.WebhookDelivery;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.domain.model.WebhookEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IngestEventServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-20T09:00:00Z");

    @Mock
    private WebhookEventRepositoryPort eventRepository;
    @Mock
    private WebhookEndpointRepositoryPort endpointRepository;
    @Mock
    private WebhookDeliveryRepositoryPort deliveryRepository;
    @Mock
    private OutboxEventRepositoryPort outboxRepository;

    private IngestEventService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new IngestEventService(
                eventRepository,
                endpointRepository,
                deliveryRepository,
                outboxRepository,
                "webhooks.deliveries",
                5,
                clock
        );
    }

    @Test
    void createsDeliveriesAndOutboxEventsOnlyForMatchingActiveEndpoints() {
        WebhookEndpoint matchingWildcard = WebhookEndpoint.create(
                UUID.randomUUID(), "All events", "https://a.example.com/hook", "whsec_a", Set.of("*"), NOW);
        WebhookEndpoint matchingSpecific = WebhookEndpoint.create(
                UUID.randomUUID(), "Orders only", "https://b.example.com/hook", "whsec_b", Set.of("order.created"), NOW);
        WebhookEndpoint nonMatching = WebhookEndpoint.create(
                UUID.randomUUID(), "Payments only", "https://c.example.com/hook", "whsec_c", Set.of("payment.paid"), NOW);

        when(eventRepository.findByIdempotencyKey("idem-1")).thenReturn(Optional.empty());
        when(eventRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(endpointRepository.findAllEnabledActive()).thenReturn(List.of(matchingWildcard, matchingSpecific, nonMatching));
        when(deliveryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(outboxRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        IngestEventResult result = service.ingest(new IngestEventCommand("idem-1", "order.created", "{\"orderId\":1}"));

        assertThat(result.idempotentReplay()).isFalse();
        assertThat(result.deliveriesCreated()).isEqualTo(2);
        assertThat(result.idempotencyKey()).isEqualTo("idem-1");

        ArgumentCaptor<WebhookDelivery> deliveryCaptor = ArgumentCaptor.forClass(WebhookDelivery.class);
        verify(deliveryRepository, times(2)).save(deliveryCaptor.capture());
        assertThat(deliveryCaptor.getAllValues())
                .allSatisfy(d -> {
                    assertThat(d.status()).isEqualTo(DeliveryStatus.PENDING);
                    assertThat(d.attemptCount()).isZero();
                    assertThat(d.maxAttempts()).isEqualTo(5);
                });

        ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository, times(2)).save(outboxCaptor.capture());
        assertThat(outboxCaptor.getAllValues())
                .allSatisfy(o -> {
                    assertThat(o.topic()).isEqualTo("webhooks.deliveries");
                    assertThat(o.status()).isEqualTo(OutboxStatus.PENDING);
                    assertThat(o.aggregateType()).isEqualTo("WEBHOOK_DELIVERY");
                });
    }

    @Test
    void returnsIdempotentResultWhenKeyAndPayloadMatchExistingEvent() {
        UUID existingId = UUID.randomUUID();
        WebhookEvent existing = new WebhookEvent(existingId, "idem-dup", "order.created", "{\"orderId\":1}", NOW);
        when(eventRepository.findByIdempotencyKey("idem-dup")).thenReturn(Optional.of(existing));
        when(deliveryRepository.countByEventId(existingId)).thenReturn(2);

        IngestEventResult result = service.ingest(new IngestEventCommand("idem-dup", "order.created", "{\"orderId\":1}"));

        assertThat(result.eventId()).isEqualTo(existingId);
        assertThat(result.idempotentReplay()).isTrue();
        assertThat(result.deliveriesCreated()).isEqualTo(2);
        verify(eventRepository, never()).save(any());
        verify(deliveryRepository, never()).save(any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    void throwsConflictWhenSameIdempotencyKeyHasDifferentPayload() {
        WebhookEvent existing = new WebhookEvent(UUID.randomUUID(), "idem-conflict", "order.created", "{\"orderId\":1}", NOW);
        when(eventRepository.findByIdempotencyKey("idem-conflict")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.ingest(new IngestEventCommand("idem-conflict", "order.created", "{\"orderId\":2}")))
                .isInstanceOf(IdempotencyConflictException.class);

        verify(deliveryRepository, never()).save(any());
        verify(outboxRepository, never()).save(any());
    }
}
