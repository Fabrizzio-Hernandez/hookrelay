package com.hookrelay.eventapi.application;

import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase.CreateEndpointCommand;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.domain.exception.ResourceNotFoundException;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.domain.service.SecretGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageEndpointServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");

    @Mock
    private WebhookEndpointRepositoryPort repository;

    private ManageEndpointService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new ManageEndpointService(repository, new SecretGenerator(), clock);
    }

    @Test
    void createGeneratesSigningSecretAndPersistsEndpoint() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        WebhookEndpoint created = service.create(new CreateEndpointCommand(
                "Billing Hook", "https://billing.example.com/hook", Set.of("invoice.paid")));

        assertThat(created.id()).isNotNull();
        assertThat(created.signingSecret()).startsWith("whsec_");
        assertThat(created.enabled()).isTrue();
        assertThat(created.deletedAt()).isNull();
        verify(repository).save(created);
    }

    @Test
    void softDeleteMarksDeletedAtInsteadOfRemovingRow() {
        UUID id = UUID.randomUUID();
        WebhookEndpoint existing = WebhookEndpoint.create(
                id, "Legacy Hook", "https://example.com/hook", "whsec_123", Set.of("*"), NOW.minusSeconds(60));
        when(repository.findActiveById(id)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.softDelete(id);

        ArgumentCaptor<WebhookEndpoint> captor = ArgumentCaptor.forClass(WebhookEndpoint.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().deletedAt()).isEqualTo(NOW);
        assertThat(captor.getValue().enabled()).isFalse();
    }

    @Test
    void softDeleteThrowsWhenEndpointNotFoundOrAlreadyDeleted() {
        UUID id = UUID.randomUUID();
        when(repository.findActiveById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.softDelete(id))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rotateSecretGeneratesNewSecret() {
        UUID id = UUID.randomUUID();
        WebhookEndpoint existing = WebhookEndpoint.create(
                id, "Orders Hook", "https://example.com/hook", "whsec_original", Set.of("*"), NOW.minusSeconds(60));
        when(repository.findActiveById(id)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        WebhookEndpoint rotated = service.rotateSecret(id);

        assertThat(rotated.signingSecret()).startsWith("whsec_");
        assertThat(rotated.signingSecret()).isNotEqualTo("whsec_original");
        assertThat(rotated.updatedAt()).isEqualTo(NOW);
    }
}
