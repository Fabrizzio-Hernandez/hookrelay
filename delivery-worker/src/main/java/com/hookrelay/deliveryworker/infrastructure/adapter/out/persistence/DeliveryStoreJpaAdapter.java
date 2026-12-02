package com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence;

import com.hookrelay.deliveryworker.application.port.out.DeliveryStorePort;
import com.hookrelay.deliveryworker.domain.model.DeliveryJob;
import com.hookrelay.deliveryworker.domain.model.DeliveryStatus;
import com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.entity.WorkerDeliveryAttemptEntity;
import com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.entity.WorkerWebhookDeliveryEntity;
import com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.repository.WorkerDeliveryAttemptJpaRepository;
import com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.repository.WorkerDeliveryJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Short-transaction persistence adapter. HTTP dispatch is NEVER called inside any method here.
 */
@Component
public class DeliveryStoreJpaAdapter implements DeliveryStorePort {

    private final WorkerDeliveryJpaRepository deliveryRepository;
    private final WorkerDeliveryAttemptJpaRepository attemptRepository;

    public DeliveryStoreJpaAdapter(
            WorkerDeliveryJpaRepository deliveryRepository,
            WorkerDeliveryAttemptJpaRepository attemptRepository
    ) {
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeliveryJob> loadDeliveryJob(UUID deliveryId) {
        return deliveryRepository.findByIdWithEventAndEndpoint(deliveryId)
                .map(d -> new DeliveryJob(
                        d.getId(),
                        d.getEvent().getId(),
                        d.getEndpoint().getId(),
                        d.getEndpoint().getTargetUrl(),
                        d.getEndpoint().getSigningSecret(),
                        d.getEvent().getPayload(),
                        d.getStatus(),
                        d.getAttemptCount(),
                        d.getMaxAttempts(),
                        d.getEndpoint().isEnabled(),
                        d.getEndpoint().getDeletedAt() != null
                ));
    }

    @Override
    @Transactional
    public int recordAttemptAndUpdateDelivery(UUID deliveryId, RecordAttemptCommand cmd) {
        Optional<WorkerWebhookDeliveryEntity> entityOpt = deliveryRepository.findById(deliveryId);
        if (entityOpt.isEmpty()) {
            return 0;
        }
        WorkerWebhookDeliveryEntity delivery = entityOpt.get();
        if (isTerminal(delivery.getStatus())) {
            return 0;
        }

        int nextAttemptNumber = delivery.getAttemptCount() + 1;

        WorkerDeliveryAttemptEntity attempt = new WorkerDeliveryAttemptEntity(
                UUID.randomUUID(),
                deliveryId,
                nextAttemptNumber,
                cmd.requestTimestamp(),
                cmd.signatureHeader(),
                cmd.httpStatus(),
                truncate(cmd.responseBodySnippet(), 1000),
                truncate(cmd.errorMessage(), 500),
                cmd.durationMs(),
                cmd.outcome(),
                cmd.attemptedAt()
        );
        attemptRepository.save(attempt);

        delivery.setAttemptCount(nextAttemptNumber);
        delivery.setStatus(cmd.resultingStatus());
        delivery.setLastHttpStatus(cmd.httpStatus());
        delivery.setLastError(truncate(cmd.errorMessage(), 500));
        delivery.setNextAttemptAt(null);
        delivery.setUpdatedAt(cmd.attemptedAt());
        deliveryRepository.saveAndFlush(delivery);

        return nextAttemptNumber;
    }

    @Override
    @Transactional
    public void markFailedPermanentWithoutAttempt(UUID deliveryId, String reason, Instant now) {
        deliveryRepository.findById(deliveryId).ifPresent(delivery -> {
            if (!isTerminal(delivery.getStatus())) {
                delivery.setStatus(DeliveryStatus.FAILED_PERMANENT);
                delivery.setLastError(truncate(reason, 500));
                delivery.setUpdatedAt(now);
                deliveryRepository.saveAndFlush(delivery);
            }
        });
    }

    @Override
    @Transactional
    public boolean markDeadLetteredIfNotTerminal(UUID deliveryId, String reason, Instant now) {
        Optional<WorkerWebhookDeliveryEntity> entityOpt = deliveryRepository.findById(deliveryId);
        if (entityOpt.isEmpty()) {
            return false;
        }
        WorkerWebhookDeliveryEntity delivery = entityOpt.get();
        if (isTerminal(delivery.getStatus()) || delivery.getStatus() == DeliveryStatus.DEAD_LETTERED) {
            return false;
        }
        delivery.setStatus(DeliveryStatus.DEAD_LETTERED);
        delivery.setLastError(truncate(reason, 500));
        delivery.setNextAttemptAt(null);
        delivery.setUpdatedAt(now);
        deliveryRepository.saveAndFlush(delivery);
        return true;
    }

    private static boolean isTerminal(DeliveryStatus status) {
        return status == DeliveryStatus.SUCCEEDED || status == DeliveryStatus.FAILED_PERMANENT;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
