package com.hookrelay.deliveryworker.application;

import com.hookrelay.deliveryworker.application.port.out.DeliveryMetricsPort;
import com.hookrelay.deliveryworker.application.port.out.DeliveryStorePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HandleDeadLetterServiceTest {

    private static final Instant NOW = Instant.parse("2026-02-01T11:00:00Z");

    @Mock
    private DeliveryStorePort deliveryStore;
    @Mock
    private DeliveryMetricsPort metrics;

    private HandleDeadLetterService service;

    @BeforeEach
    void setUp() {
        service = new HandleDeadLetterService(deliveryStore, metrics, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void marksDeadLetteredAndIncrementsMetricWhenTransitioned() {
        UUID deliveryId = UUID.randomUUID();
        when(deliveryStore.markDeadLetteredIfNotTerminal(deliveryId, "Retries exhausted", NOW)).thenReturn(true);

        service.markDeadLettered(deliveryId, "Retries exhausted");

        verify(metrics).recordDeadLettered();
    }

    @Test
    void doesNotIncrementMetricWhenDeliveryWasAlreadyTerminal() {
        UUID deliveryId = UUID.randomUUID();
        when(deliveryStore.markDeadLetteredIfNotTerminal(deliveryId, "Retries exhausted", NOW)).thenReturn(false);

        service.markDeadLettered(deliveryId, "Retries exhausted");

        verify(metrics, never()).recordDeadLettered();
    }
}
