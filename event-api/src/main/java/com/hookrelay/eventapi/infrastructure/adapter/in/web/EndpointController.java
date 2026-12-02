package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase.CreateEndpointCommand;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase.UpdateEndpointCommand;
import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.infrastructure.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/endpoints")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Webhook Endpoints", description = "Manage webhook subscriptions and signing secrets")
public class EndpointController {

    private final ManageEndpointUseCase manageEndpointUseCase;

    public EndpointController(ManageEndpointUseCase manageEndpointUseCase) {
        this.manageEndpointUseCase = manageEndpointUseCase;
    }

    @PostMapping
    @Operation(summary = "Create a webhook endpoint (returns plaintext signingSecret once)")
    public ResponseEntity<EndpointWithSecretResponse> create(@Valid @RequestBody CreateEndpointRequest request) {
        WebhookEndpoint created = manageEndpointUseCase.create(new CreateEndpointCommand(
                request.name(),
                request.targetUrl(),
                request.eventTypes()
        ));
        return ResponseEntity
                .created(URI.create("/api/v1/endpoints/" + created.id()))
                .body(EndpointWithSecretResponse.from(created));
    }

    @GetMapping
    @Operation(summary = "List active webhook endpoints (signingSecret is never exposed)")
    public PageResult<EndpointResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int clampedSize = Math.min(Math.max(size, 1), 100);
        PageResult<WebhookEndpoint> result = manageEndpointUseCase.listActive(Math.max(page, 0), clampedSize);
        return new PageResult<>(
                result.content().stream().map(EndpointResponse::from).toList(),
                result.page(),
                result.size(),
                result.totalElements(),
                result.totalPages()
        );
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get active webhook endpoint metadata (signingSecret is never exposed)")
    public EndpointResponse getById(@PathVariable UUID id) {
        return EndpointResponse.from(manageEndpointUseCase.getActiveById(id));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Partially update a webhook endpoint")
    public EndpointResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateEndpointRequest request) {
        WebhookEndpoint updated = manageEndpointUseCase.update(id, new UpdateEndpointCommand(
                request.name(),
                request.targetUrl(),
                request.eventTypes(),
                request.enabled()
        ));
        return EndpointResponse.from(updated);
    }

    @PostMapping("/{id}/rotate-secret")
    @Operation(summary = "Rotate endpoint HMAC signing secret (returns new plaintext signingSecret once)")
    public EndpointWithSecretResponse rotateSecret(@PathVariable UUID id) {
        return EndpointWithSecretResponse.from(manageEndpointUseCase.rotateSecret(id));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Soft-delete a webhook endpoint while preserving delivery audit history")
    public ResponseEntity<Void> softDelete(@PathVariable UUID id) {
        manageEndpointUseCase.softDelete(id);
        return ResponseEntity.noContent().build();
    }

    public record CreateEndpointRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 2048) String targetUrl,
            Set<String> eventTypes
    ) {
    }

    public record UpdateEndpointRequest(
            @Size(max = 120) String name,
            @Size(max = 2048) String targetUrl,
            Set<String> eventTypes,
            Boolean enabled
    ) {
    }

    /** Public metadata DTO — intentionally omits signingSecret. */
    public record EndpointResponse(
            UUID id,
            String name,
            String targetUrl,
            Set<String> eventTypes,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt
    ) {
        static EndpointResponse from(WebhookEndpoint e) {
            return new EndpointResponse(
                    e.id(),
                    e.name(),
                    e.targetUrl(),
                    e.eventTypes(),
                    e.enabled(),
                    e.createdAt(),
                    e.updatedAt()
            );
        }
    }

    /** Returned ONLY on POST create and POST rotate-secret. */
    public record EndpointWithSecretResponse(
            UUID id,
            String name,
            String targetUrl,
            String signingSecret,
            Set<String> eventTypes,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt
    ) {
        static EndpointWithSecretResponse from(WebhookEndpoint e) {
            return new EndpointWithSecretResponse(
                    e.id(),
                    e.name(),
                    e.targetUrl(),
                    e.signingSecret(),
                    e.eventTypes(),
                    e.enabled(),
                    e.createdAt(),
                    e.updatedAt()
            );
        }
    }
}
