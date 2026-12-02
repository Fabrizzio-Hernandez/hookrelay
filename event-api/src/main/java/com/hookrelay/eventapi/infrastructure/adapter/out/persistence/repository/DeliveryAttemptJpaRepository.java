package com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository;

import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.DeliveryAttemptEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DeliveryAttemptJpaRepository extends JpaRepository<DeliveryAttemptEntity, UUID> {

    List<DeliveryAttemptEntity> findByDeliveryIdOrderByAttemptNumberDesc(UUID deliveryId);
}
