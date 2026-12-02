package com.hookrelay.eventapi.domain.model;

import com.hookrelay.eventapi.domain.exception.DomainValidationException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookEndpointTest {

    private static final Instant T0 = Instant.parse("2026-01-10T10:00:00Z");
    private static final Instant T1 = Instant.parse("2026-01-10T11:00:00Z");

    @Test
    void matchesAnyEventTypeWhenWildcardSubscribed() {
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                UUID.randomUUID(), "Orders hook", "https://example.com/webhooks",
                "whsec_abc123", Set.of("*"), T0);

        assertThat(endpoint.isActive()).isTrue();
        assertThat(endpoint.matchesEventType("order.created")).isTrue();
        assertThat(endpoint.matchesEventType("payment.failed")).isTrue();
    }

    @Test
    void matchesOnlySubscribedEventTypes() {
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                UUID.randomUUID(), "Payments hook", "https://example.com/payments",
                "whsec_abc123", Set.of("payment.succeeded", "payment.failed"), T0);

        assertThat(endpoint.matchesEventType("payment.succeeded")).isTrue();
        assertThat(endpoint.matchesEventType("order.created")).isFalse();
    }

    @Test
    void softDeleteDisablesEndpointAndSetsDeletedAt() {
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                UUID.randomUUID(), "Orders hook", "https://example.com/webhooks",
                "whsec_abc123", Set.of("*"), T0);

        WebhookEndpoint deleted = endpoint.markDeleted(T1);

        assertThat(deleted.isDeleted()).isTrue();
        assertThat(deleted.enabled()).isFalse();
        assertThat(deleted.isActive()).isFalse();
        assertThat(deleted.deletedAt()).isEqualTo(T1);
        assertThat(deleted.updatedAt()).isEqualTo(T1);
        assertThat(deleted.matchesEventType("order.created")).isFalse();
    }

    @Test
    void rotateSecretUpdatesSecretAndTimestamp() {
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                UUID.randomUUID(), "Orders hook", "https://example.com/webhooks",
                "whsec_old", Set.of("*"), T0);

        WebhookEndpoint rotated = endpoint.rotateSecret("whsec_new", T1);

        assertThat(rotated.signingSecret()).isEqualTo("whsec_new");
        assertThat(rotated.updatedAt()).isEqualTo(T1);
        assertThat(rotated.createdAt()).isEqualTo(T0);
    }

    @Test
    void rejectsNonHttpTargetUrl() {
        assertThatThrownBy(() -> WebhookEndpoint.create(
                UUID.randomUUID(), "Bad URL", "ftp://example.com/hook",
                "whsec_abc123", Set.of("*"), T0))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("http");
    }

    @Test
    void updateAppliesNonNullFieldsOnly() {
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                UUID.randomUUID(), "Initial", "https://example.com/v1",
                "whsec_abc123", Set.of("order.created"), T0);

        WebhookEndpoint updated = endpoint.update("Renamed", null, Set.of("order.paid"), false, T1);

        assertThat(updated.name()).isEqualTo("Renamed");
        assertThat(updated.targetUrl()).isEqualTo("https://example.com/v1");
        assertThat(updated.eventTypes()).containsExactly("order.paid");
        assertThat(updated.enabled()).isFalse();
        assertThat(updated.signingSecret()).isEqualTo("whsec_abc123");
        assertThat(updated.updatedAt()).isEqualTo(T1);
    }
}
