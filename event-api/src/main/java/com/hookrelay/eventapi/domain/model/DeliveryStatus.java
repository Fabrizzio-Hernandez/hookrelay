package com.hookrelay.eventapi.domain.model;

public enum DeliveryStatus {
    PENDING,
    IN_PROGRESS,
    SUCCEEDED,
    RETRYING,
    DEAD_LETTERED,
    FAILED_PERMANENT
}
