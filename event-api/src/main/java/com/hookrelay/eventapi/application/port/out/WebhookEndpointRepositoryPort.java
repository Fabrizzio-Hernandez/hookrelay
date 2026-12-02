package com.hookrelay.eventapi.application.port.out;

import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookEndpointRepositoryPort {

    WebhookEndpoint save(WebhookEndpoint endpoint);

    Optional<WebhookEndpoint> findActiveById(UUID id);

    Optional<WebhookEndpoint> findByIdIncludingDeleted(UUID id);

    PageResult<WebhookEndpoint> findAllActive(int page, int size);

    List<WebhookEndpoint> findAllEnabledActive();

    Optional<WebhookEndpoint> findActiveByTargetUrl(String targetUrl);
}
