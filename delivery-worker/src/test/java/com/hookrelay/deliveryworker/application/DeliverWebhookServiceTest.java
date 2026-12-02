package com.hookrelay.deliveryworker.application;

import com.hookrelay.deliveryworker.application.port.out.DeliveryMetricsPort;
import com.hookrelay.deliveryworker.application.port.out.DeliveryStorePort;
import com.hookrelay.deliveryworker.application.port.out.DeliveryStorePort.RecordAttemptCommand;
import com.hookrelay.deliveryworker.application.port.out.WebhookHttpClientPort;
import com.hookrelay.deliveryworker.domain.exception.RetryableDeliveryException;
import com.hookrelay.deliveryworker.domain.model.AttemptOutcome;
import com.hookrelay.deliveryworker.domain.model.DeliveryJob;
import com.hookrelay.deliveryworker.domain.model.DeliveryStatus;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchRequest;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchResult;
import com.hookrelay.deliveryworker.domain.service.DeliveryOutcomeClassifier;
import com.hookrelay.deliveryworker.domain.service.HmacSigner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeliverWebhookServiceTest {

    private static final Instant NOW = Instant.parse("2026-02-01T10:00:00Z");

    @Mock
    private DeliveryStorePort deliveryStore;
    @Mock
    private WebhookHttpClientPort httpClient;
    @Mock
    private DeliveryMetricsPort metrics;

    private DeliverWebhookService service;

    @BeforeEach
    void setUp() {
        service = new DeliverWebhookService(
                deliveryStore,
                httpClient,
                metrics,
                new HmacSigner(),
                new DeliveryOutcomeClassifier(),
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void deliversSignedWebhookAndPersistsSucceededStatus() {
        DeliveryJob job = sampleJob(DeliveryStatus.PENDING, 0, 5);
        when(deliveryStore.loadDeliveryJob(job.deliveryId())).thenReturn(Optional.of(job));
        when(httpClient.dispatch(any())).thenReturn(HttpDispatchResult.httpResponse(200, "ok", 45L));
        when(deliveryStore.recordAttemptAndUpdateDelivery(eq(job.deliveryId()), any())).thenReturn(1);

        service.deliver(job.deliveryId());

        ArgumentCaptor<HttpDispatchRequest> reqCaptor = ArgumentCaptor.forClass(HttpDispatchRequest.class);
        verify(httpClient).dispatch(reqCaptor.capture());
        assertThat(reqCaptor.getValue().timestampEpochSeconds()).isEqualTo(NOW.getEpochSecond());
        assertThat(reqCaptor.getValue().signatureHeader()).startsWith("v1=");
        assertThat(reqCaptor.getValue().rawPayload()).isEqualTo("{\"order\":1}");

        ArgumentCaptor<RecordAttemptCommand> cmdCaptor = ArgumentCaptor.forClass(RecordAttemptCommand.class);
        verify(deliveryStore).recordAttemptAndUpdateDelivery(eq(job.deliveryId()), cmdCaptor.capture());
        assertThat(cmdCaptor.getValue().resultingStatus()).isEqualTo(DeliveryStatus.SUCCEEDED);
        assertThat(cmdCaptor.getValue().outcome()).isEqualTo(AttemptOutcome.SUCCESS);
        verify(metrics).recordSucceeded(45L);
    }

    @Test
    void ignoresRedeliveryCleanlyWhenAlreadySucceededOrFailedPermanent() {
        DeliveryJob succeeded = sampleJob(DeliveryStatus.SUCCEEDED, 1, 5);
        DeliveryJob permanent = sampleJob(DeliveryStatus.FAILED_PERMANENT, 1, 5);
        when(deliveryStore.loadDeliveryJob(succeeded.deliveryId())).thenReturn(Optional.of(succeeded));
        when(deliveryStore.loadDeliveryJob(permanent.deliveryId())).thenReturn(Optional.of(permanent));

        service.deliver(succeeded.deliveryId());
        service.deliver(permanent.deliveryId());

        verifyNoInteractions(httpClient, metrics);
        verify(deliveryStore, never()).recordAttemptAndUpdateDelivery(any(), any());
    }

    @Test
    void marks400AsFailedPermanentWithoutThrowingRetryException() {
        DeliveryJob job = sampleJob(DeliveryStatus.PENDING, 0, 5);
        when(deliveryStore.loadDeliveryJob(job.deliveryId())).thenReturn(Optional.of(job));
        when(httpClient.dispatch(any())).thenReturn(HttpDispatchResult.httpResponse(400, "invalid", 25L));
        when(deliveryStore.recordAttemptAndUpdateDelivery(eq(job.deliveryId()), any())).thenReturn(1);

        service.deliver(job.deliveryId());

        ArgumentCaptor<RecordAttemptCommand> cmdCaptor = ArgumentCaptor.forClass(RecordAttemptCommand.class);
        verify(deliveryStore).recordAttemptAndUpdateDelivery(eq(job.deliveryId()), cmdCaptor.capture());
        assertThat(cmdCaptor.getValue().resultingStatus()).isEqualTo(DeliveryStatus.FAILED_PERMANENT);
        assertThat(cmdCaptor.getValue().outcome()).isEqualTo(AttemptOutcome.NON_RETRYABLE_FAILURE);
        verify(metrics).recordFailedPermanent(25L);
    }

    @Test
    void persistsAttemptBeforeThrowingRetryableExceptionOn500() {
        DeliveryJob job = sampleJob(DeliveryStatus.PENDING, 2, 5);
        when(deliveryStore.loadDeliveryJob(job.deliveryId())).thenReturn(Optional.of(job));
        when(httpClient.dispatch(any())).thenReturn(HttpDispatchResult.httpResponse(500, "boom", 80L));
        when(deliveryStore.recordAttemptAndUpdateDelivery(eq(job.deliveryId()), any())).thenReturn(3);

        assertThatThrownBy(() -> service.deliver(job.deliveryId()))
                .isInstanceOf(RetryableDeliveryException.class)
                .hasMessageContaining("500");

        InOrder order = inOrder(httpClient, deliveryStore, metrics);
        order.verify(httpClient).dispatch(any());
        order.verify(deliveryStore).recordAttemptAndUpdateDelivery(eq(job.deliveryId()), any());
        order.verify(metrics).recordRetried(80L);
    }

    @Test
    void executesManualReplayEvenWhenPriorAttemptsReachedPreviousMaxAttempts() {
        DeliveryJob replayed = sampleJob(DeliveryStatus.PENDING, 5, 5);
        when(deliveryStore.loadDeliveryJob(replayed.deliveryId())).thenReturn(Optional.of(replayed));
        when(httpClient.dispatch(any())).thenReturn(HttpDispatchResult.httpResponse(200, "ok", 18L));
        when(deliveryStore.recordAttemptAndUpdateDelivery(eq(replayed.deliveryId()), any())).thenReturn(6);

        service.deliver(replayed.deliveryId());

        verify(httpClient).dispatch(any());
        verify(deliveryStore).recordAttemptAndUpdateDelivery(eq(replayed.deliveryId()), any());
        verify(metrics).recordSucceeded(18L);
    }

    private static DeliveryJob sampleJob(DeliveryStatus status, int attempts, int maxAttempts) {
        return new DeliveryJob(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "https://receiver.example.com/webhook",
                "whsec_test_key",
                "{\"order\":1}",
                status,
                attempts,
                maxAttempts,
                true,
                false
        );
    }
}
