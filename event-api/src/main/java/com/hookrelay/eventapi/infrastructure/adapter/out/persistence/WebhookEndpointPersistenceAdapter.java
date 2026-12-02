package com.hookrelay.eventapi.infrastructure.adapter.out.persistence;

import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.WebhookEndpointEntity;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository.WebhookEndpointJpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class WebhookEndpointPersistenceAdapter implements WebhookEndpointRepositoryPort {

    private final WebhookEndpointJpaRepository jpaRepository;

    public WebhookEndpointPersistenceAdapter(WebhookEndpointJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public WebhookEndpoint save(WebhookEndpoint endpoint) {
        WebhookEndpointEntity entity = jpaRepository.findById(endpoint.id())
                .map(existing -> {
                    existing.setName(endpoint.name());
                    existing.setTargetUrl(endpoint.targetUrl());
                    existing.setSigningSecret(endpoint.signingSecret());
                    existing.setEventTypes(joinEventTypes(endpoint.eventTypes()));
                    existing.setEnabled(endpoint.enabled());
                    existing.setUpdatedAt(endpoint.updatedAt());
                    existing.setDeletedAt(endpoint.deletedAt());
                    return existing;
                })
                .orElseGet(() -> toEntity(endpoint));
        return toDomain(jpaRepository.saveAndFlush(entity));
    }

    @Override
    public Optional<WebhookEndpoint> findActiveById(UUID id) {
        return jpaRepository.findByIdAndDeletedAtIsNull(id).map(this::toDomain);
    }

    @Override
    public Optional<WebhookEndpoint> findByIdIncludingDeleted(UUID id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public PageResult<WebhookEndpoint> findAllActive(int page, int size) {
        Page<WebhookEndpointEntity> result = jpaRepository.findAllByDeletedAtIsNullOrderByCreatedAtDesc(
                PageRequest.of(page, size));
        return new PageResult<>(
                result.getContent().stream().map(this::toDomain).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    @Override
    public List<WebhookEndpoint> findAllEnabledActive() {
        return jpaRepository.findAllByEnabledTrueAndDeletedAtIsNull().stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public Optional<WebhookEndpoint> findActiveByTargetUrl(String targetUrl) {
        return jpaRepository.findFirstByTargetUrlAndDeletedAtIsNull(targetUrl).map(this::toDomain);
    }

    private WebhookEndpointEntity toEntity(WebhookEndpoint d) {
        return new WebhookEndpointEntity(
                d.id(),
                d.name(),
                d.targetUrl(),
                d.signingSecret(),
                joinEventTypes(d.eventTypes()),
                d.enabled(),
                d.createdAt(),
                d.updatedAt(),
                d.deletedAt()
        );
    }

    private WebhookEndpoint toDomain(WebhookEndpointEntity e) {
        return new WebhookEndpoint(
                e.getId(),
                e.getName(),
                e.getTargetUrl(),
                e.getSigningSecret(),
                splitEventTypes(e.getEventTypes()),
                e.isEnabled(),
                e.getCreatedAt(),
                e.getUpdatedAt(),
                e.getDeletedAt()
        );
    }

    private static String joinEventTypes(Set<String> eventTypes) {
        return String.join(",", eventTypes);
    }

    private static Set<String> splitEventTypes(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of("*");
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
