package com.hookrelay.deliveryworker.application;

import com.hookrelay.deliveryworker.application.port.in.DeliverWebhookUseCase;
import com.hookrelay.deliveryworker.application.port.out.DeliveryMetricsPort;
import com.hookrelay.deliveryworker.application.port.out.DeliveryStorePort;
import com.hookrelay.deliveryworker.application.port.out.DeliveryStorePort.RecordAttemptCommand;
import com.hookrelay.deliveryworker.application.port.out.WebhookHttpClientPort;
import com.hookrelay.deliveryworker.domain.exception.RetryableDeliveryException;
import com.hookrelay.deliveryworker.domain.model.DeliveryJob;
import com.hookrelay.deliveryworker.domain.model.DeliveryStatus;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchRequest;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchResult;
import com.hookrelay.deliveryworker.domain.service.DeliveryOutcomeClassifier;
import com.hookrelay.deliveryworker.domain.service.DeliveryOutcomeClassifier.Classification;
import com.hookrelay.deliveryworker.domain.service.HmacSigner;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Coordinates webhook delivery WITHOUT holding a database transaction open during the outbound HTTP call:
 * 1) Short read of delivery + event + endpoint snapshot
 * 2) Idempotency guard (SUCCEEDED / FAILED_PERMANENT ignored cleanly)
 * 3) Outbound signed HTTP POST outside any DB transaction
 * 4) Short write transaction persisting delivery_attempts + updating webhook_deliveries (@Version)
 * 5) Throws RetryableDeliveryException after commit only for transient failures
 */
public class DeliverWebhookService implements DeliverWebhookUseCase {

    private final DeliveryStorePort deliveryStore;
    private final WebhookHttpClientPort httpClient;
    private final DeliveryMetricsPort metrics;
    private final HmacSigner hmacSigner;
    private final DeliveryOutcomeClassifier classifier;
    private final Clock clock;

    public DeliverWebhookService(
            DeliveryStorePort deliveryStore,
            WebhookHttpClientPort httpClient,
            DeliveryMetricsPort metrics,
            HmacSigner hmacSigner,
            DeliveryOutcomeClassifier classifier,
            Clock clock
    ) {
        this.deliveryStore = deliveryStore;
        this.httpClient = httpClient;
        this.metrics = metrics;
        this.hmacSigner = hmacSigner;
        this.classifier = classifier;
        this.clock = clock;
    }

    @Override
    public void deliver(UUID deliveryId) {
        Optional<DeliveryJob> jobOpt = deliveryStore.loadDeliveryJob(deliveryId);
        if (jobOpt.isEmpty()) {
            return;
        }

        DeliveryJob job = jobOpt.get();
        if (job.isAlreadyTerminal()) {
            return;
        }

        if (!job.isEndpointDeliverable()) {
            deliveryStore.markFailedPermanentWithoutAttempt(
                    deliveryId, "Target endpoint is disabled or deleted", Instant.now(clock));
            metrics.recordFailedPermanent(0L);
            return;
        }

        Instant requestTime = Instant.now(clock);
        long timestamp = requestTime.getEpochSecond();
        String signature = hmacSigner.sign(job.signingSecret(), timestamp, job.rawPayload());

        HttpDispatchRequest request = new HttpDispatchRequest(
                job.deliveryId(),
                job.eventId(),
                job.targetUrl(),
                timestamp,
                signature,
                job.rawPayload()
        );

        // Executed strictly outside any database transaction so HikariCP connections are never held during HTTP I/O.
        HttpDispatchResult result = httpClient.dispatch(request);
        Classification classification = classifier.classify(result);

        String errorSummary = buildErrorSummary(result, classification);
        int persistedAttempt = deliveryStore.recordAttemptAndUpdateDelivery(
                deliveryId,
                new RecordAttemptCommand(
                        timestamp,
                        signature,
                        result.httpStatus(),
                        result.responseBodySnippet(),
                        errorSummary,
                        result.durationMs(),
                        classification.outcome(),
                        classification.deliveryStatus(),
                        Instant.now(clock)
                )
        );

        if (persistedAttempt == 0) {
            return;
        }

        if (classification.deliveryStatus() == DeliveryStatus.SUCCEEDED) {
            metrics.recordSucceeded(result.durationMs());
            return;
        }

        if (classification.deliveryStatus() == DeliveryStatus.FAILED_PERMANENT) {
            metrics.recordFailedPermanent(result.durationMs());
            return;
        }

        metrics.recordRetried(result.durationMs());
        throw new RetryableDeliveryException(
                "Delivery " + deliveryId + " failed attempt #" + persistedAttempt + ": " + errorSummary);
    }

    private static String buildErrorSummary(HttpDispatchResult result, Classification classification) {
        if (!classification.retryable() && classification.deliveryStatus() == DeliveryStatus.SUCCEEDED) {
            return null;
        }
        if (result.errorMessage() != null && !result.errorMessage().isBlank()) {
            return truncate(result.errorMessage(), 500);
        }
        if (result.httpStatus() != null) {
            return "HTTP " + result.httpStatus();
        }
        return "Delivery failed";
    }

    private static String truncate(String value, int maxLen) {
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
