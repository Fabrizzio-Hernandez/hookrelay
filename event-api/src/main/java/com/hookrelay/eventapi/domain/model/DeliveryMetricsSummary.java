package com.hookrelay.eventapi.domain.model;

public record DeliveryMetricsSummary(
        long total,
        long pending,
        long inProgress,
        long retrying,
        long succeeded,
        long deadLettered,
        long failedPermanent
) {
}
