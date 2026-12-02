package com.hookrelay.eventapi.infrastructure.adapter.out.persistence;

import com.hookrelay.eventapi.application.port.out.WebhookEventRepositoryPort;
import com.hookrelay.eventapi.domain.model.WebhookEvent;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.entity.WebhookEventEntity;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.repository.WebhookEventJpaRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class WebhookEventPersistenceAdapter implements WebhookEventRepositoryPort {

    private final WebhookEventJpaRepository jpaRepository;

    public WebhookEventPersistenceAdapter(WebhookEventJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public Optional<WebhookEvent> findByIdempotencyKey(String idempotencyKey) {
        return jpaRepository.findByIdempotencyKey(idempotencyKey).map(this::toDomain);
    }

    @Override
    public WebhookEvent save(WebhookEvent event) {
        WebhookEventEntity entity = new WebhookEventEntity(
                event.id(),
                event.idempotencyKey(),
                event.eventType(),
                event.payload(),
                event.createdAt()
        );
        return toDomain(jpaRepository.saveAndFlush(entity));
    }

    private WebhookEvent toDomain(WebhookEventEntity e) {
        return new WebhookEvent(
                e.getId(),
                e.getIdempotencyKey(),
                e.getEventType(),
                e.getPayload(),
                e.getCreatedAt()
        );
    }
}
