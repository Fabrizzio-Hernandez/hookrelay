package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.domain.exception.ResourceNotFoundException;
import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.domain.service.SecretGenerator;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

public class ManageEndpointService implements ManageEndpointUseCase {

    private final WebhookEndpointRepositoryPort repository;
    private final SecretGenerator secretGenerator;
    private final Clock clock;

    public ManageEndpointService(
            WebhookEndpointRepositoryPort repository,
            SecretGenerator secretGenerator,
            Clock clock
    ) {
        this.repository = repository;
        this.secretGenerator = secretGenerator;
        this.clock = clock;
    }

    @Override
    public WebhookEndpoint create(CreateEndpointCommand command) {
        Instant now = Instant.now(clock);
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                UUID.randomUUID(),
                command.name(),
                command.targetUrl(),
                secretGenerator.generate(),
                command.eventTypes(),
                now
        );
        return repository.save(endpoint);
    }

    @Override
    public PageResult<WebhookEndpoint> listActive(int page, int size) {
        return repository.findAllActive(page, size);
    }

    @Override
    public WebhookEndpoint getActiveById(UUID id) {
        return repository.findActiveById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Webhook endpoint not found: " + id));
    }

    @Override
    public WebhookEndpoint update(UUID id, UpdateEndpointCommand command) {
        WebhookEndpoint existing = getActiveById(id);
        WebhookEndpoint updated = existing.update(
                command.name(),
                command.targetUrl(),
                command.eventTypes(),
                command.enabled(),
                Instant.now(clock)
        );
        return repository.save(updated);
    }

    @Override
    public WebhookEndpoint rotateSecret(UUID id) {
        WebhookEndpoint existing = getActiveById(id);
        WebhookEndpoint rotated = existing.rotateSecret(secretGenerator.generate(), Instant.now(clock));
        return repository.save(rotated);
    }

    @Override
    public void softDelete(UUID id) {
        WebhookEndpoint existing = getActiveById(id);
        WebhookEndpoint deleted = existing.markDeleted(Instant.now(clock));
        repository.save(deleted);
    }
}
