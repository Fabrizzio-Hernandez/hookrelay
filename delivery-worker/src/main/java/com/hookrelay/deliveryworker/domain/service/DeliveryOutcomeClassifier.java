package com.hookrelay.deliveryworker.domain.service;

import com.hookrelay.deliveryworker.domain.model.AttemptOutcome;
import com.hookrelay.deliveryworker.domain.model.DeliveryStatus;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchResult;

public class DeliveryOutcomeClassifier {

    public Classification classify(HttpDispatchResult result) {
        if (result.timedOut()) {
            return new Classification(AttemptOutcome.TIMEOUT, DeliveryStatus.RETRYING, true);
        }
        if (result.networkError() || result.httpStatus() == null) {
            return new Classification(AttemptOutcome.RETRYABLE_FAILURE, DeliveryStatus.RETRYING, true);
        }
        int status = result.httpStatus();
        if (status >= 200 && status <= 299) {
            return new Classification(AttemptOutcome.SUCCESS, DeliveryStatus.SUCCEEDED, false);
        }
        if (status == 408 || status == 429 || status >= 500) {
            return new Classification(AttemptOutcome.RETRYABLE_FAILURE, DeliveryStatus.RETRYING, true);
        }
        return new Classification(AttemptOutcome.NON_RETRYABLE_FAILURE, DeliveryStatus.FAILED_PERMANENT, false);
    }

    public record Classification(
            AttemptOutcome outcome,
            DeliveryStatus deliveryStatus,
            boolean retryable
    ) {
    }
}
