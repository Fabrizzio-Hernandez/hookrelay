package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.hookrelay.eventapi.application.port.in.IngestEventUseCase;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventCommand;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventResult;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase.CreateEndpointCommand;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase.UpdateEndpointCommand;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.ReceivedWebhookRecord;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.SandboxConfig;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.SandboxMode;
import com.hookrelay.eventapi.infrastructure.config.HookRelayProperties;
import com.hookrelay.eventapi.infrastructure.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Operator-facing controls for the built-in sandbox receiver (JWT protected).
 * The trigger endpoint calls the ingestion use case in-process so the browser never holds the API key.
 */
@RestController
@RequestMapping("/api/v1/sandbox")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Sandbox Controls", description = "Switch failure modes, inspect received webhooks, bootstrap target, and fire test events")
public class SandboxManagementController {

    static final String SANDBOX_ENDPOINT_NAME = "HookRelay Sandbox";
    static final String DEFAULT_SANDBOX_EVENT_TYPE = "sandbox.test";

    private final SandboxStateStore store;
    private final ManageEndpointUseCase manageEndpointUseCase;
    private final IngestEventUseCase ingestEventUseCase;
    private final WebhookEndpointRepositoryPort endpointRepository;
    private final HookRelayProperties properties;

    public SandboxManagementController(
            SandboxStateStore store,
            ManageEndpointUseCase manageEndpointUseCase,
            IngestEventUseCase ingestEventUseCase,
            WebhookEndpointRepositoryPort endpointRepository,
            HookRelayProperties properties
    ) {
        this.store = store;
        this.manageEndpointUseCase = manageEndpointUseCase;
        this.ingestEventUseCase = ingestEventUseCase;
        this.endpointRepository = endpointRepository;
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

    @PostMapping("/bootstrap")
    @Operation(summary = "Register or retrieve the built-in sandbox webhook endpoint in one click using the internal configured URL")
    public ResponseEntity<SandboxBootstrapResponse> bootstrapEndpoint() {
        BootstrapOutcome outcome = ensureSandboxEndpoint();
        SandboxBootstrapResponse body = SandboxBootstrapResponse.from(outcome.endpoint(), outcome.created());
        if (outcome.created()) {
            return ResponseEntity
                    .created(URI.create("/api/v1/endpoints/" + outcome.endpoint().id()))
                    .body(body);
        }
        return ResponseEntity.ok(body);
    }

    @PostMapping("/trigger")
    @Operation(summary = "Fire a sample event through the real ingestion flow towards the sandbox endpoint")
    public ResponseEntity<TriggerResponse> fireTestEvent(@Valid @RequestBody(required = false) TriggerRequest request) {
        WebhookEndpoint sandboxEndpoint = ensureSandboxEndpoint().endpoint();
        String eventType = (request != null && request.eventType() != null && !request.eventType().isBlank())
                ? request.eventType().trim()
                : DEFAULT_SANDBOX_EVENT_TYPE;
        String payload = (request != null && request.payload() != null && !request.payload().isBlank())
                ? request.payload()
                : "{\"source\":\"sandbox\",\"orderId\":\"" + UUID.randomUUID() + "\",\"amountCents\":4999}";
        String idempotencyKey = "sandbox-" + UUID.randomUUID();

        IngestEventResult result = ingestEventUseCase.ingest(
                new IngestEventCommand(idempotencyKey, eventType, payload));

        return ResponseEntity.accepted().body(new TriggerResponse(
                result.eventId(), idempotencyKey, sandboxEndpoint.id(), eventType, result.deliveriesCreated()));
    }

    private BootstrapOutcome ensureSandboxEndpoint() {
        String receiveUrl = properties.sandbox().receiveUrl();
        Optional<WebhookEndpoint> existingOpt = endpointRepository.findActiveByTargetUrl(receiveUrl);
        if (existingOpt.isPresent()) {
            WebhookEndpoint existing = existingOpt.get();
            if (!existing.enabled()) {
                existing = manageEndpointUseCase.update(
                        existing.id(), new UpdateEndpointCommand(null, null, null, true));
            }
            return new BootstrapOutcome(existing, false);
        }

        WebhookEndpoint created = manageEndpointUseCase.create(
                new CreateEndpointCommand(SANDBOX_ENDPOINT_NAME, receiveUrl, Set.of(DEFAULT_SANDBOX_EVENT_TYPE)));
        return new BootstrapOutcome(created, true);
    }

    private record BootstrapOutcome(WebhookEndpoint endpoint, boolean created) {
    }

    public record SandboxConfigRequest(@NotNull SandboxMode mode, Long timeoutDelayMs) {
    }

    public record TriggerRequest(
            @Size(max = 100) String eventType,
            @Size(max = 65536) String payload
    ) {
    }

    /** Public sandbox endpoint metadata — intentionally omits signingSecret. */
    public record SandboxBootstrapResponse(
            UUID id,
            String name,
            String targetUrl,
            Set<String> eventTypes,
            boolean enabled,
            boolean created,
            Instant createdAt,
            Instant updatedAt
    ) {
        static SandboxBootstrapResponse from(WebhookEndpoint endpoint, boolean created) {
            return new SandboxBootstrapResponse(
                    endpoint.id(),
                    endpoint.name(),
                    endpoint.targetUrl(),
                    endpoint.eventTypes(),
                    endpoint.enabled(),
                    created,
                    endpoint.createdAt(),
                    endpoint.updatedAt()
            );
        }
    }

    public record TriggerResponse(
            UUID eventId,
            String idempotencyKey,
            UUID sandboxEndpointId,
            String eventType,
            int deliveriesCreated
    ) {
    }
}
