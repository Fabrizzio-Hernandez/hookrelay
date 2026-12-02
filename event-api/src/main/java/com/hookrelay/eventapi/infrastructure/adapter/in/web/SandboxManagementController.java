package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.hookrelay.eventapi.application.port.in.IngestEventUseCase;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventCommand;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventResult;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase.CreateEndpointCommand;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.ReceivedWebhookRecord;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.SandboxConfig;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.SandboxMode;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.WebhookEndpointPersistenceAdapter;
import com.hookrelay.eventapi.infrastructure.config.HookRelayProperties;
import com.hookrelay.eventapi.infrastructure.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Operator-facing controls for the built-in sandbox receiver (JWT protected).
 * The trigger endpoint calls the ingestion use case in-process so the browser never holds the API key.
 */
@RestController
@RequestMapping("/api/v1/sandbox")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Sandbox Controls", description = "Switch failure modes, inspect received webhooks, and fire test events")
public class SandboxManagementController {

    private static final String SANDBOX_ENDPOINT_NAME = "HookRelay Sandbox";

    private final SandboxStateStore store;
    private final ManageEndpointUseCase manageEndpointUseCase;
    private final IngestEventUseCase ingestEventUseCase;
    private final WebhookEndpointPersistenceAdapter endpointAdapter;
    private final HookRelayProperties properties;

    public SandboxManagementController(
            SandboxStateStore store,
            ManageEndpointUseCase manageEndpointUseCase,
            IngestEventUseCase ingestEventUseCase,
            WebhookEndpointPersistenceAdapter endpointAdapter,
            HookRelayProperties properties
    ) {
        this.store = store;
        this.manageEndpointUseCase = manageEndpointUseCase;
        this.ingestEventUseCase = ingestEventUseCase;
        this.endpointAdapter = endpointAdapter;
        this.properties = properties;
    }

    @GetMapping("/config")
    @Operation(summary = "Current sandbox failure mode")
    public SandboxConfig readConfig() {
        return store.currentConfig();
    }

    @PutMapping("/config")
    @Operation(summary = "Change sandbox failure mode (OK_200, ERROR_500, RATE_LIMIT_429, TIMEOUT)")
    public SandboxConfig changeConfig(@Valid @RequestBody SandboxConfigRequest request) {
        return store.updateConfig(request.mode(), request.timeoutDelayMs());
    }

    @GetMapping("/requests")
    @Operation(summary = "Webhooks received by the sandbox, newest first")
    public List<ReceivedWebhookRecord> receivedRequests() {
        return store.listReceived();
    }

    @DeleteMapping("/requests")
    @Operation(summary = "Clear the sandbox request log")
    public ResponseEntity<Void> clearRequests() {
        store.clearReceived();
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/trigger")
    @Operation(summary = "Fire a sample event through the real ingestion flow towards the sandbox endpoint")
    public ResponseEntity<TriggerResponse> fireTestEvent() {
        UUID sandboxEndpointId = ensureSandboxEndpoint();
        String idempotencyKey = "sandbox-" + UUID.randomUUID();
        String samplePayload = "{\"source\":\"sandbox\",\"orderId\":\"" + UUID.randomUUID() + "\",\"amountCents\":4999}";

        IngestEventResult result = ingestEventUseCase.ingest(
                new IngestEventCommand(idempotencyKey, "sandbox.test", samplePayload));

        return ResponseEntity.accepted().body(new TriggerResponse(
                result.eventId(), idempotencyKey, sandboxEndpointId, result.deliveriesCreated()));
    }

    private UUID ensureSandboxEndpoint() {
        String receiveUrl = properties.sandbox().receiveUrl();
        return endpointAdapter.findActiveByTargetUrl(receiveUrl)
                .map(existing -> existing.id())
                .orElseGet(() -> manageEndpointUseCase.create(
                        new CreateEndpointCommand(SANDBOX_ENDPOINT_NAME, receiveUrl, Set.of("sandbox.test"))).id());
    }

    public record SandboxConfigRequest(@NotNull SandboxMode mode, Long timeoutDelayMs) {
    }

    public record TriggerResponse(UUID eventId, String idempotencyKey, UUID sandboxEndpointId, int deliveriesCreated) {
    }
}
