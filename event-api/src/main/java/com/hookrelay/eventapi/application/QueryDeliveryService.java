package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.in.QueryDeliveryUseCase;
import com.hookrelay.eventapi.application.port.out.WebhookDeliveryRepositoryPort;
import com.hookrelay.eventapi.domain.exception.ResourceNotFoundException;
import com.hookrelay.eventapi.domain.model.DeliveryDetailView;
import com.hookrelay.eventapi.domain.model.DeliveryMetricsSummary;
import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.DeliverySummaryView;
import com.hookrelay.eventapi.domain.model.PageResult;

import java.util.UUID;

public class QueryDeliveryService implements QueryDeliveryUseCase {

    private final WebhookDeliveryRepositoryPort deliveryRepository;

    public QueryDeliveryService(WebhookDeliveryRepositoryPort deliveryRepository) {
        this.deliveryRepository = deliveryRepository;
    }

    @Override
    public PageResult<DeliverySummaryView> listDeliveries(DeliveryStatus status, UUID endpointId, int page, int size) {
        return deliveryRepository.findSummaries(status, endpointId, page, size);
    }

    @Override
    public DeliveryDetailView getDeliveryDetail(UUID deliveryId) {
        return deliveryRepository.findDetailById(deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook delivery not found: " + deliveryId));
    }

    @Override
    public DeliveryMetricsSummary getMetricsSummary() {
        return deliveryRepository.getMetricsSummary();
    }
}
