package com.hookrelay.deliveryworker.domain.model;

public enum AttemptOutcome {
    SUCCESS,
    RETRYABLE_FAILURE,
    NON_RETRYABLE_FAILURE,
    TIMEOUT
}
