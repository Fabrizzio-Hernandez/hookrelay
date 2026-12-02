package com.hookrelay.eventapi.domain.model;

public enum AttemptOutcome {
    SUCCESS,
    RETRYABLE_FAILURE,
    NON_RETRYABLE_FAILURE,
    TIMEOUT
}
