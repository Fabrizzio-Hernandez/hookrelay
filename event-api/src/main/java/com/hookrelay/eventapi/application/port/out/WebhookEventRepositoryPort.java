package com.hookrelay.eventapi.application.port.out;

import com.hookrelay.eventapi.domain.model.WebhookEvent;

import java.util.Optional;

public interface WebhookEventRepositoryPort {

    Optional<WebhookEvent> findByIdempotencyKey(String idempotencyKey);

    WebhookEvent save(WebhookEvent event);
}
