package com.hookrelay.deliveryworker.integration;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.hookrelay.deliveryworker.domain.service.HmacSigner;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("it")
@Import(WorkerTestContainers.class)
class DeliveryWorkerIT {

    private static WireMockServer wireMock;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private HmacSigner hmacSigner;

    @Autowired
    private MeterRegistry meterRegistry;

    @BeforeAll
    static void startWireMock() {
        wireMock = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        wireMock.start();
    }

    @AfterAll
    static void stopWireMock() {
        if (wireMock != null) {
            wireMock.stop();
        }
    }

    @BeforeEach
    void resetState() {
        wireMock.resetAll();
        jdbcTemplate.execute(
                "TRUNCATE TABLE outbox_events, delivery_attempts, webhook_deliveries, webhook_events, webhook_endpoints");
    }

    @Test
    void deliversSignedWebhook200AndIgnoresDuplicateKafkaRedelivery() throws Exception {
        wireMock.stubFor(post(urlEqualTo("/ok"))
                .willReturn(aResponse().withStatus(200).withBody("{\"received\":true}")));

        String secret = "whsec_integration_ok";
        String payload = "{\"orderId\":\"ORD-200\",\"total\":1500}";
        SeededDelivery seeded = seedDelivery(wireMock.baseUrl() + "/ok", secret, payload);

        publishDeliveryMessage(seeded, false);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            String status = queryStatus(seeded.deliveryId());
            assertThat(status).isEqualTo("SUCCEEDED");
        });

        List<LoggedRequest> requests = wireMock.findAll(postRequestedFor(urlEqualTo("/ok")));
        assertThat(requests).hasSize(1);
        LoggedRequest req = requests.get(0);
        assertThat(req.getHeader("X-HookRelay-Delivery-Id")).isEqualTo(seeded.deliveryId().toString());
        assertThat(req.getHeader("X-HookRelay-Event-Id")).isEqualTo(seeded.eventId().toString());
        long ts = Long.parseLong(req.getHeader("X-HookRelay-Timestamp"));
        String expectedSignature = hmacSigner.sign(secret, ts, payload);
        assertThat(req.getHeader("X-HookRelay-Signature")).isEqualTo(expectedSignature);
        assertThat(req.getBodyAsString()).isEqualTo(payload);

        // Simulate Kafka redelivery of the same message -> must be idempotent (no second HTTP call)
        publishDeliveryMessage(seeded, false);
        Thread.sleep(1000);

        assertThat(wireMock.findAll(postRequestedFor(urlEqualTo("/ok")))).hasSize(1);
        assertThat(queryAttemptCount(seeded.deliveryId())).isEqualTo(1);
        assertThat(queryVersion(seeded.deliveryId())).isGreaterThanOrEqualTo(1L);
    }

    @Test
    void marks400AsFailedPermanentWithoutRetrying() throws Exception {
        wireMock.stubFor(post(urlEqualTo("/bad"))
                .willReturn(aResponse().withStatus(400).withBody("invalid schema")));

        SeededDelivery seeded = seedDelivery(wireMock.baseUrl() + "/bad", "whsec_bad", "{\"bad\":true}");
        double dltBefore = counterValue("hookrelay.deliveries.dlt");

        publishDeliveryMessage(seeded, false);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(queryStatus(seeded.deliveryId())).isEqualTo("FAILED_PERMANENT"));

        Thread.sleep(1000);
        assertThat(wireMock.findAll(postRequestedFor(urlEqualTo("/bad")))).hasSize(1);
        assertThat(queryAttemptCount(seeded.deliveryId())).isEqualTo(1);
        assertThat(queryAttemptOutcomes(seeded.deliveryId())).containsExactly("NON_RETRYABLE_FAILURE");
        assertThat(counterValue("hookrelay.deliveries.dlt")).isEqualTo(dltBefore);
    }

    @Test
    void retriesTransient500And429Until200Recovery() {
        wireMock.stubFor(post(urlEqualTo("/flaky"))
                .inScenario("FlakyReceiver")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(500).withBody("internal error"))
                .willSetStateTo("SECOND_ATTEMPT"));

        wireMock.stubFor(post(urlEqualTo("/flaky"))
                .inScenario("FlakyReceiver")
                .whenScenarioStateIs("SECOND_ATTEMPT")
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "1").withBody("rate limited"))
                .willSetStateTo("THIRD_ATTEMPT"));

        wireMock.stubFor(post(urlEqualTo("/flaky"))
                .inScenario("FlakyReceiver")
                .whenScenarioStateIs("THIRD_ATTEMPT")
                .willReturn(aResponse().withStatus(200).withBody("recovered")));

        SeededDelivery seeded = seedDelivery(wireMock.baseUrl() + "/flaky", "whsec_flaky", "{\"retry\":true}");

        publishDeliveryMessage(seeded, false);

        await().atMost(Duration.ofSeconds(25)).untilAsserted(() ->
                assertThat(queryStatus(seeded.deliveryId())).isEqualTo("SUCCEEDED"));

        assertThat(queryAttemptCount(seeded.deliveryId())).isEqualTo(3);
        assertThat(queryAttemptNumbers(seeded.deliveryId())).containsExactly(1, 2, 3);
        assertThat(queryAttemptHttpStatuses(seeded.deliveryId())).containsExactly(500, 429, 200);
    }

    @Test
    void routesExhaustedTimeoutsToDltAndContinuesMonotonicAttemptsOnManualReplay() {
        // Delay 1500ms exceeds read-timeout-ms=800 -> deterministic TIMEOUT on all 3 attempts
        wireMock.stubFor(post(urlEqualTo("/slow"))
                .willReturn(aResponse().withFixedDelay(1500).withStatus(200).withBody("too late")));

        SeededDelivery seeded = seedDelivery(wireMock.baseUrl() + "/slow", "whsec_slow", "{\"slow\":true}");
        double dltBefore = counterValue("hookrelay.deliveries.dlt");

        publishDeliveryMessage(seeded, false);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(queryStatus(seeded.deliveryId())).isEqualTo("DEAD_LETTERED"));

        assertThat(queryAttemptCount(seeded.deliveryId())).isEqualTo(3);
        assertThat(queryAttemptNumbers(seeded.deliveryId())).containsExactly(1, 2, 3);
        assertThat(queryAttemptOutcomes(seeded.deliveryId())).containsExactly("TIMEOUT", "TIMEOUT", "TIMEOUT");
        assertThat(counterValue("hookrelay.deliveries.dlt")).isEqualTo(dltBefore + 1.0);

        // Now receiver recovers and operator triggers a manual replay -> attempt_number continues monotonically at 4
        wireMock.resetAll();
        wireMock.stubFor(post(urlEqualTo("/slow"))
                .willReturn(aResponse().withStatus(200).withBody("replayed ok")));

        jdbcTemplate.update(
                "UPDATE webhook_deliveries SET status = 'PENDING', updated_at = NOW(), version = version + 1 WHERE id = ?",
                seeded.deliveryId());

        publishDeliveryMessage(seeded, true);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(queryStatus(seeded.deliveryId())).isEqualTo("SUCCEEDED"));

        assertThat(queryAttemptCount(seeded.deliveryId())).isEqualTo(4);
        assertThat(queryAttemptNumbers(seeded.deliveryId())).containsExactly(1, 2, 3, 4);
        assertThat(queryAttemptOutcomes(seeded.deliveryId()))
                .containsExactly("TIMEOUT", "TIMEOUT", "TIMEOUT", "SUCCESS");
    }

    private SeededDelivery seedDelivery(String targetUrl, String secret, String payload) {
        UUID endpointId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID deliveryId = UUID.randomUUID();

        jdbcTemplate.update("""
                INSERT INTO webhook_endpoints (id, name, target_url, signing_secret, event_types, enabled)
                VALUES (?, 'WireMock Receiver', ?, ?, '*', TRUE)
                """, endpointId, targetUrl, secret);

        jdbcTemplate.update("""
                INSERT INTO webhook_events (id, idempotency_key, event_type, payload)
                VALUES (?, ?, 'order.created', ?)
                """, eventId, "idem-" + eventId, payload);

        jdbcTemplate.update("""
                INSERT INTO webhook_deliveries (id, event_id, endpoint_id, status, attempt_count, max_attempts, version)
                VALUES (?, ?, ?, 'PENDING', 0, 3, 0)
                """, deliveryId, eventId, endpointId);

        return new SeededDelivery(deliveryId, eventId, endpointId);
    }

    private void publishDeliveryMessage(SeededDelivery seeded, boolean replay) {
        String json = "{\"deliveryId\":\"" + seeded.deliveryId()
                + "\",\"eventId\":\"" + seeded.eventId()
                + "\",\"endpointId\":\"" + seeded.endpointId()
                + "\",\"replay\":" + replay + "}";
        kafkaTemplate.send("webhooks.deliveries", seeded.endpointId().toString(), json).join();
    }

    private String queryStatus(UUID deliveryId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM webhook_deliveries WHERE id = ?", String.class, deliveryId);
    }

    private int queryAttemptCount(UUID deliveryId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT attempt_count FROM webhook_deliveries WHERE id = ?", Integer.class, deliveryId);
        return count != null ? count : 0;
    }

    private long queryVersion(UUID deliveryId) {
        Long version = jdbcTemplate.queryForObject(
                "SELECT version FROM webhook_deliveries WHERE id = ?", Long.class, deliveryId);
        return version != null ? version : 0L;
    }

    private List<Integer> queryAttemptNumbers(UUID deliveryId) {
        return jdbcTemplate.queryForList(
                "SELECT attempt_number FROM delivery_attempts WHERE delivery_id = ? ORDER BY attempt_number ASC",
                Integer.class, deliveryId);
    }

    private List<Integer> queryAttemptHttpStatuses(UUID deliveryId) {
        return jdbcTemplate.queryForList(
                "SELECT http_status FROM delivery_attempts WHERE delivery_id = ? ORDER BY attempt_number ASC",
                Integer.class, deliveryId);
    }

    private List<String> queryAttemptOutcomes(UUID deliveryId) {
        return jdbcTemplate.queryForList(
                "SELECT outcome FROM delivery_attempts WHERE delivery_id = ? ORDER BY attempt_number ASC",
                String.class, deliveryId);
    }

    private double counterValue(String name) {
        var counter = meterRegistry.find(name).counter();
        return counter != null ? counter.count() : 0.0;
    }

    private record SeededDelivery(UUID deliveryId, UUID eventId, UUID endpointId) {
    }
}
