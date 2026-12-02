package com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository;

import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.DeliverySummaryView;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.WebhookDeliveryEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookDeliveryJpaRepository extends JpaRepository<WebhookDeliveryEntity, UUID> {

    int countByEventId(UUID eventId);

    @Query(value = """
            SELECT new com.hookrelay.eventapi.domain.model.DeliverySummaryView(
                d.id,
                e.id,
                e.eventType,
                ep.id,
                ep.name,
                ep.targetUrl,
                d.status,
                d.attemptCount,
                d.maxAttempts,
                d.lastHttpStatus,
                d.lastError,
                d.nextAttemptAt,
                d.createdAt,
                d.updatedAt
            )
            FROM WebhookDeliveryEntity d
            JOIN d.event e
            JOIN d.endpoint ep
            WHERE (:status IS NULL OR d.status = :status)
              AND (:endpointId IS NULL OR ep.id = :endpointId)
            ORDER BY d.createdAt DESC
            """,
            countQuery = """
            SELECT COUNT(d)
            FROM WebhookDeliveryEntity d
            WHERE (:status IS NULL OR d.status = :status)
              AND (:endpointId IS NULL OR d.endpoint.id = :endpointId)
            """)
    Page<DeliverySummaryView> findSummaries(
            @Param("status") DeliveryStatus status,
            @Param("endpointId") UUID endpointId,
            Pageable pageable
    );

    @Query("""
            SELECT d
            FROM WebhookDeliveryEntity d
            JOIN FETCH d.event e
            JOIN FETCH d.endpoint ep
            WHERE d.id = :id
            """)
    Optional<WebhookDeliveryEntity> findByIdWithEventAndEndpoint(@Param("id") UUID id);

    @Query("""
            SELECT d.status, COUNT(d)
            FROM WebhookDeliveryEntity d
            GROUP BY d.status
            """)
    List<Object[]> countGroupedByStatus();
}
