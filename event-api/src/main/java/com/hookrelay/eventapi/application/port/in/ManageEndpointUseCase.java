package com.hookrelay.eventapi.application.port.in;

import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;

import java.util.Set;
import java.util.UUID;

public interface ManageEndpointUseCase {

    WebhookEndpoint create(CreateEndpointCommand command);

    PageResult<WebhookEndpoint> listActive(int page, int size);

    WebhookEndpoint getActiveById(UUID id);

    WebhookEndpoint update(UUID id, UpdateEndpointCommand command);

    WebhookEndpoint rotateSecret(UUID id);

    void softDelete(UUID id);

    record CreateEndpointCommand(String name, String targetUrl, Set<String> eventTypes) {
    }

    record UpdateEndpointCommand(String name, String targetUrl, Set<String> eventTypes, Boolean enabled) {
    }
}
