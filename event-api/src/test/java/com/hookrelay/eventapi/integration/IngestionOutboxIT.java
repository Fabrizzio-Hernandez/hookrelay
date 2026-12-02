package com.hookrelay.eventapi.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.hookrelay.eventapi.application.port.in.RelayOutboxUseCase;
import com.hookrelay.eventapi.domain.service.HmacSignatureService;
import jakarta.persistence.EntityManagerFactory;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.kafka.KafkaConnectionDetails;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IngestionOutboxIT extends AbstractEventApiIT {

    @Autowired
    RelayOutboxUseCase relayOutboxUseCase;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Autowired
    HmacSignatureService hmacSignatureService;

    @Autowired
    KafkaConnectionDetails kafkaConnectionDetails;

    @Test
    void ingestionRequiresApiKey() throws Exception {
        mockMvc.perform(post("/api/v1/events")
                        .header("Idempotency-Key", "no-key-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventType\":\"order.created\",\"payload\":{\"id\":1}}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sameIdempotencyKeyCreatesOneEventAndRejectsDifferentPayload() throws Exception {
        createEndpoint(adminBearer(), "[\"invoice.paid\"]");
        String key = "idem-" + UUID.randomUUID();
        String body = "{\"eventType\":\"invoice.paid\",\"payload\":{\"invoice\":\"INV-1\"}}";

        MvcResult first = sendEvent(key, body);
        assertThat(first.getResponse().getStatus()).isEqualTo(202);
        MvcResult second = sendEvent(key, body);
        assertThat(second.getResponse().getStatus()).isEqualTo(200);
        assertThat(readJson(second).get("idempotentReplay").asBoolean()).isTrue();
        assertThat(readJson(second).get("eventId").asText()).isEqualTo(readJson(first).get("eventId").asText());

        Integer events = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM webhook_events WHERE idempotency_key = ?", Integer.class, key);
        assertThat(events).isEqualTo(1);

        MvcResult conflicting = sendEvent(key, "{\"eventType\":\"invoice.paid\",\"payload\":{\"invoice\":\"INV-2\"}}");
        assertThat(conflicting.getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    void outboxRelayPublishesDeliveryMessageToKafka() throws Exception {
        String bearer = adminBearer();
        UUID endpointId = createEndpoint(bearer, "[\"shipment.sent\"]");
        MvcResult ingested = sendEvent("idem-" + UUID.randomUUID(),
                "{\"eventType\":\"shipment.sent\",\"payload\":{\"tracking\":\"TRK-9\"}}");
        String eventId = readJson(ingested).get("eventId").asText();

        assertThat(relayOutboxUseCase.relayPendingBatch()).isEqualTo(1);

        try (KafkaConsumer<String, String> consumer = newConsumer()) {
            consumer.subscribe(List.of("webhooks.deliveries"));

            List<ConsumerRecord<String, String>> matching = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 20_000;
            while (matching.isEmpty() && System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(r -> {
                    if (r.value().contains(eventId)) {
                        matching.add(r);
                    }
                });
            }
            assertThat(matching).hasSize(1);
            assertThat(matching.get(0).key()).isEqualTo(endpointId.toString());
        }

        Integer pending = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM outbox_events WHERE status = 'PENDING'", Integer.class);
        assertThat(pending).isZero();
    }

    @Test
    void replayKeepsAttemptCountAndEnqueuesNewOutboxRow() throws Exception {
        String bearer = adminBearer();
        createEndpoint(bearer, "[\"refund.issued\"]");
        MvcResult ingested = sendEvent("idem-" + UUID.randomUUID(),
                "{\"eventType\":\"refund.issued\",\"payload\":{\"refund\":\"R-3\"}}");
        UUID eventId = UUID.fromString(readJson(ingested).get("eventId").asText());
        UUID deliveryId = jdbcTemplate.queryForObject(
                "SELECT id FROM webhook_deliveries WHERE event_id = ?", UUID.class, eventId);

        jdbcTemplate.update("""
                UPDATE webhook_deliveries
                SET status = 'DEAD_LETTERED', attempt_count = 5, last_http_status = 500, version = version + 1
                WHERE id = ?""", deliveryId);

        MvcResult replay = mockMvc.perform(post("/api/v1/deliveries/{id}/replay", deliveryId).header("Authorization", bearer))
                .andExpect(status().isAccepted())
                .andReturn();
        JsonNode replayJson = readJson(replay);
        assertThat(replayJson.get("status").asText()).isEqualTo("PENDING");
        assertThat(replayJson.get("attemptCount").asInt()).isEqualTo(5);
        assertThat(replayJson.get("maxAttempts").asInt()).isEqualTo(10);

        Integer outboxRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?", Integer.class, deliveryId);
        assertThat(outboxRows).isEqualTo(2);

        mockMvc.perform(post("/api/v1/deliveries/{id}/replay", deliveryId).header("Authorization", bearer))
                .andExpect(status().isConflict());
    }

    @Test
    void paginatedDeliveryListingExecutesWithoutNPlusOneQueries() throws Exception {
        String bearer = adminBearer();
        createEndpoint(bearer, "[\"nplus.check\"]");
        createEndpoint(bearer, "[\"nplus.check\"]");
        for (int i = 0; i < 5; i++) {
            sendEvent("idem-" + UUID.randomUUID(), "{\"eventType\":\"nplus.check\",\"payload\":{\"n\":" + i + "}}");
        }

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        MvcResult page = mockMvc.perform(get("/api/v1/deliveries")
                        .param("page", "0")
                        .param("size", "20")
                        .header("Authorization", bearer))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = readJson(page);
        assertThat(json.get("content")).hasSize(10);
        assertThat(json.get("totalElements").asLong()).isEqualTo(10);
        // 1 DTO projection SELECT (+ at most 1 COUNT query when needed) -> proves zero N+1!
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(2);
    }

    @Test
    void sandboxReceiverVerifiesHmacAndExposesOpenApiAndHealth() throws Exception {
        String bearer = adminBearer();

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());

        // Trigger creates the sandbox endpoint automatically and ingests a real event
        MvcResult triggered = mockMvc.perform(post("/api/v1/sandbox/trigger").header("Authorization", bearer))
                .andExpect(status().isAccepted())
                .andReturn();
        UUID sandboxEndpointId = UUID.fromString(readJson(triggered).get("sandboxEndpointId").asText());
        String secret = jdbcTemplate.queryForObject(
                "SELECT signing_secret FROM webhook_endpoints WHERE id = ?", String.class, sandboxEndpointId);

        // Switch mode to 429 and deliver a validly signed webhook directly to /sandbox/receive
        mockMvc.perform(put("/api/v1/sandbox/config")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"RATE_LIMIT_429\"}"))
                .andExpect(status().isOk());

        long ts = Instant.now().getEpochSecond();
        String rawPayload = "{\"ping\":true}";
        String signature = hmacSignatureService.sign(secret, ts, rawPayload);

        mockMvc.perform(post("/api/v1/sandbox/receive")
                        .header("X-HookRelay-Delivery-Id", UUID.randomUUID().toString())
                        .header("X-HookRelay-Event-Id", UUID.randomUUID().toString())
                        .header("X-HookRelay-Timestamp", String.valueOf(ts))
                        .header("X-HookRelay-Signature", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rawPayload))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.signatureValid").value(true));

        // Reset sandbox mode back to OK_200
        mockMvc.perform(put("/api/v1/sandbox/config")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"OK_200\"}"))
                .andExpect(status().isOk());
    }

    private MvcResult sendEvent(String idempotencyKey, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/events")
                        .header("X-API-Key", API_KEY)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
    }

    private KafkaConsumer<String, String> newConsumer() {
        return new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, String.join(",", kafkaConnectionDetails.getBootstrapServers()),
                ConsumerConfig.GROUP_ID_CONFIG, "it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
    }
}
