package com.hookrelay.deliveryworker.domain.service;

import com.hookrelay.deliveryworker.domain.model.AttemptOutcome;
import com.hookrelay.deliveryworker.domain.model.DeliveryStatus;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchResult;
import com.hookrelay.deliveryworker.domain.service.DeliveryOutcomeClassifier.Classification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class DeliveryOutcomeClassifierTest {

    private final DeliveryOutcomeClassifier classifier = new DeliveryOutcomeClassifier();

    @ParameterizedTest
    @ValueSource(ints = {200, 201, 202, 204})
    void classifies2xxAsSuccess(int status) {
        Classification c = classifier.classify(HttpDispatchResult.httpResponse(status, "ok", 42L));

        assertThat(c.outcome()).isEqualTo(AttemptOutcome.SUCCESS);
        assertThat(c.deliveryStatus()).isEqualTo(DeliveryStatus.SUCCEEDED);
        assertThat(c.retryable()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 410, 422})
    void classifiesNonRecoverable4xxAsFailedPermanent(int status) {
        Classification c = classifier.classify(HttpDispatchResult.httpResponse(status, "bad request", 30L));

        assertThat(c.outcome()).isEqualTo(AttemptOutcome.NON_RETRYABLE_FAILURE);
        assertThat(c.deliveryStatus()).isEqualTo(DeliveryStatus.FAILED_PERMANENT);
        assertThat(c.retryable()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {408, 429, 500, 502, 503, 504})
    void classifies408And429And5xxAsRetryable(int status) {
        Classification c = classifier.classify(HttpDispatchResult.httpResponse(status, "upstream err", 50L));

        assertThat(c.outcome()).isEqualTo(AttemptOutcome.RETRYABLE_FAILURE);
        assertThat(c.deliveryStatus()).isEqualTo(DeliveryStatus.RETRYING);
        assertThat(c.retryable()).isTrue();
    }

    @Test
    void classifiesTimeoutAsRetryableTimeout() {
        Classification c = classifier.classify(HttpDispatchResult.timeout("Read timed out", 5001L));

        assertThat(c.outcome()).isEqualTo(AttemptOutcome.TIMEOUT);
        assertThat(c.deliveryStatus()).isEqualTo(DeliveryStatus.RETRYING);
        assertThat(c.retryable()).isTrue();
    }

    @Test
    void classifiesNetworkFailureAsRetryable() {
        Classification c = classifier.classify(HttpDispatchResult.networkError("Connection refused", 12L));

        assertThat(c.outcome()).isEqualTo(AttemptOutcome.RETRYABLE_FAILURE);
        assertThat(c.deliveryStatus()).isEqualTo(DeliveryStatus.RETRYING);
        assertThat(c.retryable()).isTrue();
    }
}
