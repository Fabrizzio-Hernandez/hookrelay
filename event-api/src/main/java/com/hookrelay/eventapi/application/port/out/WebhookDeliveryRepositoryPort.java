package com.hookrelay.eventapi.application.port.out;

import com.hookrelay.eventapi.domain.model.DeliveryDetailView;
import com.hookrelay.eventapi.domain.model.DeliveryMetricsSummary;
import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.DeliverySummaryView;
import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookDelivery;

import java.util.Optional;
import java.util.UUID;

public interface WebhookDeliveryRepositoryPort {

    WebhookDelivery save(WebhookDelivery delivery);

    Optional<WebhookDelivery> findById(UUID id);

    int countByEventId(UUID eventId);

    PageResult<DeliverySummaryView> findSummaries(DeliveryStatus status, UUID endpointId, int page, int size);

    Optional<DeliveryDetailView> findDetailById(UUID deliveryId);

    DeliveryMetricsSummary getMetricsSummary();
}
