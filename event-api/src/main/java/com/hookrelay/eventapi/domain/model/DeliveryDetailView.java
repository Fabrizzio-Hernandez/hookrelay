package com.hookrelay.eventapi.domain.model;

import java.util.List;

public record DeliveryDetailView(
        DeliverySummaryView summary,
        String payload,
        List<DeliveryAttempt> attempts
) {
}
