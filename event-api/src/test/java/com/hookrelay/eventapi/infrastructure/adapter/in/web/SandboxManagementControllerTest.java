package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.hookrelay.eventapi.application.port.in.IngestEventUseCase;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventCommand;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventResult;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase.CreateEndpointCommand;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase.UpdateEndpointCommand;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxManagementController.SandboxBootstrapResponse;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxManagementController.TriggerRequest;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxManagementController.TriggerResponse;
import com.hookrelay.eventapi.infrastructure.config.HookRelayProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SandboxManagementControllerTest {

    private static final String INTERNAL_BASE_URL = "http://event-api:8080";
    private static final String INTERNAL_RECEIVE_URL = INTERNAL_BASE_URL + "/api/v1/sandbox/receive";
    private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");

    @Mock
    private ManageEndpointUseCase manageEndpointUseCase;

    @Mock
    private IngestEventUseCase ingestEventUseCase;

    @Mock
    private WebhookEndpointRepositoryPort endpointRepository;

    private SandboxManagementController controller;

    @BeforeEach
    void setUp() {
        HookRelayProperties properties = new HookRelayProperties(
                new HookRelayProperties.KafkaProperties("webhooks.deliveries"),
                new HookRelayProperties.OutboxProperties(1000L, 50, 10, false),
                new HookRelayProperties.DeliveryProperties(5),
                new HookRelayProperties.SandboxProperties(INTERNAL_BASE_URL, 50),
                new HookRelayProperties.SecurityProperties(
                        "api-key",
                        "hookrelay-dev-jwt-secret-key-must-be-at-least-32-bytes-long",
                        3600L,
                        "admin",
                        "hookrelay",
                        List.of("http://localhost:4200")
                )
        );
        SandboxStateStore stateStore = new SandboxStateStore(properties);
        controller = new SandboxManagementController(
                stateStore,
                manageEndpointUseCase,
                ingestEventUseCase,
                endpointRepository,
                properties
        );
    }

    @Test
    void bootstrapCreatesSandboxEndpointUsingConfiguredInternalUrlWhenMissing() {
        UUID endpointId = UUID.randomUUID();
        WebhookEndpoint created = new WebhookEndpoint(
                endpointId,
                SandboxManagementController.SANDBOX_ENDPOINT_NAME,
                INTERNAL_RECEIVE_URL,
                "whsec_should_not_be_returned",
                Set.of(SandboxManagementController.DEFAULT_SANDBOX_EVENT_TYPE),
                true,
                NOW,
                NOW,
                null
        );
        when(endpointRepository.findActiveByTargetUrl(INTERNAL_RECEIVE_URL)).thenReturn(Optional.empty());
        when(manageEndpointUseCase.create(any(CreateEndpointCommand.class))).thenReturn(created);

        ResponseEntity<SandboxBootstrapResponse> response = controller.bootstrapEndpoint();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getHeaders().getLocation()).hasToString("/api/v1/endpoints/" + endpointId);
        SandboxBootstrapResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.id()).isEqualTo(endpointId);
        assertThat(body.targetUrl()).isEqualTo(INTERNAL_RECEIVE_URL);
        assertThat(body.created()).isTrue();
        assertThat(body.enabled()).isTrue();
        assertThat(body.eventTypes()).containsExactly("sandbox.test");

        ArgumentCaptor<CreateEndpointCommand> captor = ArgumentCaptor.forClass(CreateEndpointCommand.class);
        verify(manageEndpointUseCase).create(captor.capture());
        assertThat(captor.getValue().targetUrl()).isEqualTo(INTERNAL_RECEIVE_URL);
        assertThat(captor.getValue().name()).isEqualTo(SandboxManagementController.SANDBOX_ENDPOINT_NAME);
    }

    @Test
    void bootstrapReturnsExistingEnabledEndpointWithoutDuplicating() {
        UUID endpointId = UUID.randomUUID();
        WebhookEndpoint existing = new WebhookEndpoint(
                endpointId,
                SandboxManagementController.SANDBOX_ENDPOINT_NAME,
                INTERNAL_RECEIVE_URL,
                "whsec_existing",
                Set.of("sandbox.test"),
                true,
                NOW,
                NOW,
                null
        );
        when(endpointRepository.findActiveByTargetUrl(INTERNAL_RECEIVE_URL)).thenReturn(Optional.of(existing));

        ResponseEntity<SandboxBootstrapResponse> response = controller.bootstrapEndpoint();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().id()).isEqualTo(endpointId);
        assertThat(response.getBody().created()).isFalse();
        assertThat(response.getBody().enabled()).isTrue();
        verify(manageEndpointUseCase, never()).create(any());
        verify(manageEndpointUseCase, never()).update(any(), any());
    }

    @Test
    void bootstrapReEnablesExistingDisabledSandboxEndpoint() {
        UUID endpointId = UUID.randomUUID();
        WebhookEndpoint disabled = new WebhookEndpoint(
                endpointId,
                SandboxManagementController.SANDBOX_ENDPOINT_NAME,
                INTERNAL_RECEIVE_URL,
                "whsec_existing",
                Set.of("sandbox.test"),
                false,
                NOW,
                NOW,
                null
        );
        WebhookEndpoint reEnabled = disabled.update(null, null, null, true, NOW.plusSeconds(10));
        when(endpointRepository.findActiveByTargetUrl(INTERNAL_RECEIVE_URL)).thenReturn(Optional.of(disabled));
        when(manageEndpointUseCase.update(eq(endpointId), any(UpdateEndpointCommand.class))).thenReturn(reEnabled);

        ResponseEntity<SandboxBootstrapResponse> response = controller.bootstrapEndpoint();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().enabled()).isTrue();
        assertThat(response.getBody().created()).isFalse();
        verify(manageEndpointUseCase).update(endpointId, new UpdateEndpointCommand(null, null, null, true));
    }

    @Test
    void triggerAutoBootstrapsEndpointAndIngestsDefaultSampleEvent() {
        UUID endpointId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        WebhookEndpoint created = new WebhookEndpoint(
                endpointId,
                SandboxManagementController.SANDBOX_ENDPOINT_NAME,
                INTERNAL_RECEIVE_URL,
                "whsec_secret",
                Set.of("sandbox.test"),
                true,
                NOW,
                NOW,
                null
        );
        when(endpointRepository.findActiveByTargetUrl(INTERNAL_RECEIVE_URL)).thenReturn(Optional.empty());
        when(manageEndpointUseCase.create(any(CreateEndpointCommand.class))).thenReturn(created);
        when(ingestEventUseCase.ingest(any(IngestEventCommand.class)))
                .thenReturn(new IngestEventResult(eventId, "sandbox-key", "sandbox.test", 1, false));

        ResponseEntity<TriggerResponse> response = controller.fireTestEvent(null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        TriggerResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.eventId()).isEqualTo(eventId);
        assertThat(body.sandboxEndpointId()).isEqualTo(endpointId);
        assertThat(body.eventType()).isEqualTo("sandbox.test");
        assertThat(body.deliveriesCreated()).isEqualTo(1);
        assertThat(body.idempotencyKey()).startsWith("sandbox-");

        ArgumentCaptor<IngestEventCommand> commandCaptor = ArgumentCaptor.forClass(IngestEventCommand.class);
        verify(ingestEventUseCase).ingest(commandCaptor.capture());
        assertThat(commandCaptor.getValue().eventType()).isEqualTo("sandbox.test");
        assertThat(commandCaptor.getValue().rawPayload()).contains("\"source\":\"sandbox\"");
    }

    @Test
    void triggerHonorsCustomEventTypeAndPayloadWhenProvided() {
        UUID endpointId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        WebhookEndpoint existing = new WebhookEndpoint(
                endpointId,
                SandboxManagementController.SANDBOX_ENDPOINT_NAME,
                INTERNAL_RECEIVE_URL,
                "whsec_secret",
                Set.of("*"),
                true,
                NOW,
                NOW,
                null
        );
        when(endpointRepository.findActiveByTargetUrl(INTERNAL_RECEIVE_URL)).thenReturn(Optional.of(existing));
        when(ingestEventUseCase.ingest(any(IngestEventCommand.class)))
                .thenReturn(new IngestEventResult(eventId, "sandbox-key", "sandbox.test", 1, false));

        ResponseEntity<TriggerResponse> response = controller.fireTestEvent(
                new TriggerRequest(" order.paid ", "{\"orderId\":\"ord_123\"}"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().eventType()).isEqualTo("order.paid");

        ArgumentCaptor<IngestEventCommand> commandCaptor = ArgumentCaptor.forClass(IngestEventCommand.class);
        verify(ingestEventUseCase).ingest(commandCaptor.capture());
        assertThat(commandCaptor.getValue().eventType()).isEqualTo("order.paid");
        assertThat(commandCaptor.getValue().rawPayload()).isEqualTo("{\"orderId\":\"ord_123\"}");
    }
}
