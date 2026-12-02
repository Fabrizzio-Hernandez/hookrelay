package com.hookrelay.eventapi.application.port.in;

import com.hookrelay.eventapi.domain.model.DeliveryDetailView;
import com.hookrelay.eventapi.domain.model.DeliveryMetricsSummary;
import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.DeliverySummaryView;
import com.hookrelay.eventapi.domain.model.PageResult;

import java.util.UUID;

public interface QueryDeliveryUseCase {

    PageResult<DeliverySummaryView> listDeliveries(DeliveryStatus status, UUID endpointId, int page, int size);

    DeliveryDetailView getDeliveryDetail(UUID deliveryId);

    DeliveryMetricsSummary getMetricsSummary();
}
