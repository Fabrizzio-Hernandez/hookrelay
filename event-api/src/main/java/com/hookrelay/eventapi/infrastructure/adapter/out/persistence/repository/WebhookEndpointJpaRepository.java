package com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository;

import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.WebhookEndpointEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookEndpointJpaRepository extends JpaRepository<WebhookEndpointEntity, UUID> {

    Optional<WebhookEndpointEntity> findByIdAndDeletedAtIsNull(UUID id);

    Page<WebhookEndpointEntity> findAllByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    List<WebhookEndpointEntity> findAllByEnabledTrueAndDeletedAtIsNull();

    Optional<WebhookEndpointEntity> findFirstByTargetUrlAndDeletedAtIsNull(String targetUrl);
}
