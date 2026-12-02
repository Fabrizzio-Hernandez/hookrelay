package com.hookrelay.eventapi.infrastructure.adapter.out.persistence;

import com.hookrelay.eventapi.application.port.out.WebhookDeliveryRepositoryPort;
import com.hookrelay.eventapi.domain.model.DeliveryAttempt;
import com.hookrelay.eventapi.domain.model.DeliveryDetailView;
import com.hookrelay.eventapi.domain.model.DeliveryMetricsSummary;
import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.DeliverySummaryView;
import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookDelivery;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.DeliveryAttemptEntity;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.WebhookDeliveryEntity;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository.DeliveryAttemptJpaRepository;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository.WebhookDeliveryJpaRepository;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository.WebhookEndpointJpaRepository;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository.WebhookEventJpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Component
public class WebhookDeliveryPersistenceAdapter implements WebhookDeliveryRepositoryPort {

    private final WebhookDeliveryJpaRepository deliveryJpaRepository;
    private final DeliveryAttemptJpaRepository attemptJpaRepository;
    private final WebhookEventJpaRepository eventJpaRepository;
    private final WebhookEndpointJpaRepository endpointJpaRepository;

    public WebhookDeliveryPersistenceAdapter(
            WebhookDeliveryJpaRepository deliveryJpaRepository,
            DeliveryAttemptJpaRepository attemptJpaRepository,
            WebhookEventJpaRepository eventJpaRepository,
            WebhookEndpointJpaRepository endpointJpaRepository
    ) {
        this.deliveryJpaRepository = deliveryJpaRepository;
        this.attemptJpaRepository = attemptJpaRepository;
        this.eventJpaRepository = eventJpaRepository;
        this.endpointJpaRepository = endpointJpaRepository;
    }

    @Override
    public WebhookDelivery save(WebhookDelivery delivery) {
        WebhookDeliveryEntity entity = deliveryJpaRepository.findById(delivery.id())
                .map(existing -> {
                    existing.setStatus(delivery.status());
                    existing.setAttemptCount(delivery.attemptCount());
                    existing.setMaxAttempts(delivery.maxAttempts());
                    existing.setLastHttpStatus(delivery.lastHttpStatus());
                    existing.setLastError(delivery.lastError());
                    existing.setNextAttemptAt(delivery.nextAttemptAt());
                    existing.setUpdatedAt(delivery.updatedAt());
                    return existing;
                })
                .orElseGet(() -> new WebhookDeliveryEntity(
                        delivery.id(),
                        eventJpaRepository.getReferenceById(delivery.eventId()),
                        endpointJpaRepository.getReferenceById(delivery.endpointId()),
                        delivery.status(),
                        delivery.attemptCount(),
                        delivery.maxAttempts(),
                        delivery.lastHttpStatus(),
                        delivery.lastError(),
                        delivery.nextAttemptAt(),
                        delivery.createdAt(),
                        delivery.updatedAt()
                ));

        WebhookDeliveryEntity saved = deliveryJpaRepository.saveAndFlush(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<WebhookDelivery> findById(UUID id) {
        return deliveryJpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public int countByEventId(UUID eventId) {
        return deliveryJpaRepository.countByEventId(eventId);
    }

    @Override
    public PageResult<DeliverySummaryView> findSummaries(DeliveryStatus status, UUID endpointId, int page, int size) {
        Page<DeliverySummaryView> result = deliveryJpaRepository.findSummaries(
                status, endpointId, PageRequest.of(page, size));
        return new PageResult<>(
                result.getContent(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    @Override
    public Optional<DeliveryDetailView> findDetailById(UUID deliveryId) {
        return deliveryJpaRepository.findByIdWithEventAndEndpoint(deliveryId)
                .map(entity -> {
                    DeliverySummaryView summary = new DeliverySummaryView(
                            entity.getId(),
                            entity.getEvent().getId(),
                            entity.getEvent().getEventType(),
                            entity.getEndpoint().getId(),
                            entity.getEndpoint().getName(),
                            entity.getEndpoint().getTargetUrl(),
                            entity.getStatus(),
                            entity.getAttemptCount(),
                            entity.getMaxAttempts(),
                            entity.getLastHttpStatus(),
                            entity.getLastError(),
                            entity.getNextAttemptAt(),
                            entity.getCreatedAt(),
                            entity.getUpdatedAt()
                    );
                    List<DeliveryAttempt> attempts = attemptJpaRepository
                            .findByDeliveryIdOrderByAttemptNumberDesc(deliveryId)
                            .stream()
                            .map(this::toAttemptDomain)
                            .toList();
                    return new DeliveryDetailView(summary, entity.getEvent().getPayload(), attempts);
                });
    }

    @Override
    public DeliveryMetricsSummary getMetricsSummary() {
        Map<DeliveryStatus, Long> counts = new EnumMap<>(DeliveryStatus.class);
        for (Object[] row : deliveryJpaRepository.countGroupedByStatus()) {
            counts.put((DeliveryStatus) row[0], (Long) row[1]);
        }
        long pending = counts.getOrDefault(DeliveryStatus.PENDING, 0L);
        long inProgress = counts.getOrDefault(DeliveryStatus.IN_PROGRESS, 0L);
        long retrying = counts.getOrDefault(DeliveryStatus.RETRYING, 0L);
        long succeeded = counts.getOrDefault(DeliveryStatus.SUCCEEDED, 0L);
        long deadLettered = counts.getOrDefault(DeliveryStatus.DEAD_LETTERED, 0L);
        long failedPermanent = counts.getOrDefault(DeliveryStatus.FAILED_PERMANENT, 0L);
        long total = pending + inProgress + retrying + succeeded + deadLettered + failedPermanent;
        return new DeliveryMetricsSummary(total, pending, inProgress, retrying, succeeded, deadLettered, failedPermanent);
    }

    private WebhookDelivery toDomain(WebhookDeliveryEntity e) {
        return new WebhookDelivery(
                e.getId(),
                e.getEvent().getId(),
                e.getEndpoint().getId(),
                e.getStatus(),
                e.getAttemptCount(),
                e.getMaxAttempts(),
                e.getLastHttpStatus(),
                e.getLastError(),
                e.getNextAttemptAt(),
                e.getVersion() != null ? e.getVersion() : 0L,
                e.getCreatedAt(),
                e.getUpdatedAt()
        );
    }

    private DeliveryAttempt toAttemptDomain(DeliveryAttemptEntity e) {
        return new DeliveryAttempt(
                e.getId(),
                e.getDeliveryId(),
                e.getAttemptNumber(),
                e.getRequestTimestamp(),
                e.getSignatureHeader(),
                e.getHttpStatus(),
                e.getResponseBodySnippet(),
                e.getErrorMessage(),
                e.getDurationMs(),
                e.getOutcome(),
                e.getAttemptedAt()
        );
    }
}
