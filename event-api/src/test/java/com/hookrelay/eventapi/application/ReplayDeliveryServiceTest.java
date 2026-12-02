package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.out.OutboxEventRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookDeliveryRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.domain.exception.InvalidDeliveryStateException;
import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.OutboxEvent;
import com.hookrelay.eventapi.domain.model.WebhookDelivery;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReplayDeliveryServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-20T10:00:00Z");

    @Mock
    private WebhookDeliveryRepositoryPort deliveryRepository;
    @Mock
    private WebhookEndpointRepositoryPort endpointRepository;
    @Mock
    private OutboxEventRepositoryPort outboxRepository;

    private ReplayDeliveryService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new ReplayDeliveryService(
                deliveryRepository,
                endpointRepository,
                outboxRepository,
                "webhooks.deliveries",
                5,
                clock
        );
    }

    @Test
    void replaysDeadLetteredDeliveryKeepingMonotonicAttemptCountAndEnqueuingOutbox() {
        UUID deliveryId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID endpointId = UUID.randomUUID();

        WebhookDelivery deadLettered = new WebhookDelivery(
                deliveryId, eventId, endpointId,
                DeliveryStatus.DEAD_LETTERED, 5, 5,
                500, "Upstream 500", null, 3L,
                NOW.minusSeconds(300), NOW.minusSeconds(10)
        );
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                endpointId, "Orders", "https://example.com/hook", "whsec_1", Set.of("*"), NOW.minusSeconds(500));

        when(deliveryRepository.findById(deliveryId)).thenReturn(Optional.of(deadLettered));
        when(endpointRepository.findActiveById(endpointId)).thenReturn(Optional.of(endpoint));
        when(deliveryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(outboxRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        WebhookDelivery replayed = service.replay(deliveryId);

        assertThat(replayed.status()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(replayed.attemptCount()).isEqualTo(5); // monotonic: never reset to 0
        assertThat(replayed.maxAttempts()).isEqualTo(10); // fresh budget of 5 attempts
        assertThat(replayed.lastError()).isNull();
        assertThat(replayed.version()).isEqualTo(3L);

        ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(outboxCaptor.capture());
        assertThat(outboxCaptor.getValue().aggregateId()).isEqualTo(deliveryId);
        assertThat(outboxCaptor.getValue().partitionKey()).isEqualTo(endpointId.toString());
        assertThat(outboxCaptor.getValue().payload()).contains("\"replay\":true");
    }

    @Test
    void rejectsReplayWhenDeliveryIsAlreadyPendingOrInProgress() {
        UUID deliveryId = UUID.randomUUID();
        WebhookDelivery pending = new WebhookDelivery(
                deliveryId, UUID.randomUUID(), UUID.randomUUID(),
                DeliveryStatus.PENDING, 0, 5,
                null, null, null, 0L, NOW, NOW
        );
        when(deliveryRepository.findById(deliveryId)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.replay(deliveryId))
                .isInstanceOf(InvalidDeliveryStateException.class);
    }

    @Test
    void rejectsReplayWhenTargetEndpointWasSoftDeleted() {
        UUID deliveryId = UUID.randomUUID();
        UUID endpointId = UUID.randomUUID();
        WebhookDelivery deadLettered = new WebhookDelivery(
                deliveryId, UUID.randomUUID(), endpointId,
                DeliveryStatus.DEAD_LETTERED, 5, 5,
                500, "err", null, 1L, NOW, NOW
        );
        when(deliveryRepository.findById(deliveryId)).thenReturn(Optional.of(deadLettered));
        when(endpointRepository.findActiveById(endpointId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.replay(deliveryId))
                .isInstanceOf(InvalidDeliveryStateException.class)
                .hasMessageContaining("deleted");
    }
}
