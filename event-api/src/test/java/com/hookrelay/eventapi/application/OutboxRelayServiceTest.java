package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.out.EventPublisherPort;
import com.hookrelay.eventapi.application.port.out.OutboxEventRepositoryPort;
import com.hookrelay.eventapi.domain.model.OutboxEvent;
import com.hookrelay.eventapi.domain.model.OutboxStatus;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-20T11:00:00Z");

    @Mock
    private OutboxEventRepositoryPort outboxRepository;
    @Mock
    private EventPublisherPort eventPublisher;

    private OutboxRelayService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new OutboxRelayService(outboxRepository, eventPublisher, 50, 3, clock);
    }

    @Test
    void publishesPendingOutboxEventsAndMarksThemPublished() {
        OutboxEvent pending = OutboxEvent.pending(
                UUID.randomUUID(), "WEBHOOK_DELIVERY", UUID.randomUUID(),
                "webhooks.deliveries", "ep-1", "{\"deliveryId\":\"1\"}", NOW.minusSeconds(5));
        when(outboxRepository.lockNextPendingBatch(50)).thenReturn(List.of(pending));
        when(outboxRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        int published = service.relayPendingBatch();

        assertThat(published).isEqualTo(1);
        verify(eventPublisher).publish("webhooks.deliveries", "ep-1", "{\"deliveryId\":\"1\"}");

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(captor.capture());
        assertThat(captor.getValue().status()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(captor.getValue().publishedAt()).isEqualTo(NOW);
    }

    @Test
    void marksOutboxFailedWhenMaxRetriesExceeded() {
        OutboxEvent almostExhausted = new OutboxEvent(
                UUID.randomUUID(), "WEBHOOK_DELIVERY", UUID.randomUUID(),
                "webhooks.deliveries", "ep-1", "{}", OutboxStatus.PENDING, 2, NOW.minusSeconds(10), null);
        when(outboxRepository.lockNextPendingBatch(50)).thenReturn(List.of(almostExhausted));
        doThrow(new RuntimeException("Kafka unavailable")).when(eventPublisher).publish(any(), any(), any());
        when(outboxRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        int published = service.relayPendingBatch();

        assertThat(published).isZero();
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(captor.capture());
        assertThat(captor.getValue().retryCount()).isEqualTo(3);
        assertThat(captor.getValue().status()).isEqualTo(OutboxStatus.FAILED);
    }
}
