package com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.repository;

import com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.entity.WorkerDeliveryAttemptEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface WorkerDeliveryAttemptJpaRepository extends JpaRepository<WorkerDeliveryAttemptEntity, UUID> {
}
