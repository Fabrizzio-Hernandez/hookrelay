package com.hookrelay.deliveryworker.infrastructure.adapter.out.http;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class RestClientWebhookDispatcherTest {

    @Test
    void truncatesLargeResponseBodiesToProtectMemory() throws IOException {
        String hugeBody = "X".repeat(25_000);
        ByteArrayInputStream stream = new ByteArrayInputStream(hugeBody.getBytes(StandardCharsets.UTF_8));

        String snippet = RestClientWebhookDispatcher.readBoundedSnippet(stream, 1000);

        assertThat(snippet).hasSize(1000).isEqualTo("X".repeat(1000));
    }

    @Test
    void returnsNullForEmptyBody() throws IOException {
        ByteArrayInputStream stream = new ByteArrayInputStream(new byte[0]);

        assertThat(RestClientWebhookDispatcher.readBoundedSnippet(stream, 1000)).isNull();
    }
}
