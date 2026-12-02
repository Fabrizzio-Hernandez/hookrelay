package com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository;

import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.WebhookEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface WebhookEventJpaRepository extends JpaRepository<WebhookEventEntity, UUID> {

    Optional<WebhookEventEntity> findByIdempotencyKey(String idempotencyKey);
}
