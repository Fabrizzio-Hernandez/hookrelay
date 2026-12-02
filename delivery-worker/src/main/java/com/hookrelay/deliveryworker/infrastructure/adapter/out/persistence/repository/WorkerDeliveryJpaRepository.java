package com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.repository;

import com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.entity.WorkerWebhookDeliveryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WorkerDeliveryJpaRepository extends JpaRepository<WorkerWebhookDeliveryEntity, UUID> {

    @Query("""
            SELECT d
            FROM WorkerWebhookDeliveryEntity d
            JOIN FETCH d.event e
            JOIN FETCH d.endpoint ep
            WHERE d.id = :id
            """)
    Optional<WorkerWebhookDeliveryEntity> findByIdWithEventAndEndpoint(@Param("id") UUID id);
}
