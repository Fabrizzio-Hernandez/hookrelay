package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.hookrelay.eventapi.domain.service.HmacSignatureService;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.ReceivedWebhookRecord;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.SandboxConfig;
import com.hookrelay.eventapi.infrastructure.adapter.in.web.SandboxStateStore.SandboxMode;
import com.hookrelay.eventapi.infrastructure.adapter.out.persistence.WebhookEndpointPersistenceAdapter;
import com.hookrelay.eventapi.infrastructure.config.HookRelayProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sandbox")
@Tag(name = "Sandbox Receiver", description = "Built-in target endpoint to simulate 200, 500, 429, and timeout responses")
public class SandboxReceiverController {

    private static final long REPLAY_WINDOW_SECONDS = 300L;

    private final SandboxStateStore store;
    private final WebhookEndpointPersistenceAdapter endpointAdapter;
    private final HmacSignatureService signatureService;
    private final HookRelayProperties properties;
    private final Clock clock;

    public SandboxReceiverController(
            SandboxStateStore store,
            WebhookEndpointPersistenceAdapter endpointAdapter,
            HmacSignatureService signatureService,
            HookRelayProperties properties,
            Clock clock
    ) {
        this.store = store;
        this.endpointAdapter = endpointAdapter;
        this.signatureService = signatureService;
        this.properties = properties;
        this.clock = clock;
    }

    @PostMapping("/receive")
    @Operation(summary = "Receive a delivered webhook, verify its HMAC signature, and reply using the configured fault mode")
    public ResponseEntity<Map<String, Object>> receiveWebhook(
            @RequestHeader(value = "X-HookRelay-Delivery-Id", required = false) String deliveryId,
            @RequestHeader(value = "X-HookRelay-Event-Id", required = false) String eventId,
            @RequestHeader(value = "X-HookRelay-Timestamp", required = false) String timestampHeader,
            @RequestHeader(value = "X-HookRelay-Signature", required = false) String signatureHeader,
            @RequestBody(required = false) String rawBody
    ) {
        String body = rawBody != null ? rawBody : "";
        Instant now = Instant.now(clock);
        boolean verified = verifyIncomingSignature(timestampHeader, signatureHeader, body, now);

        SandboxConfig activeConfig = store.currentConfig();
        int httpStatus = statusForMode(activeConfig.mode());

        store.record(new ReceivedWebhookRecord(
                UUID.randomUUID(),
                now,
                deliveryId,
                eventId,
                timestampHeader,
                signatureHeader,
                verified,
                body,
                activeConfig.mode(),
                httpStatus
        ));

        if (activeConfig.mode() == SandboxMode.TIMEOUT) {
            simulateDelay(activeConfig.timeoutDelayMs());
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(Map.of("mode", "TIMEOUT", "signatureValid", verified));
        }

        if (activeConfig.mode() == SandboxMode.RATE_LIMIT_429) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, "2")
                    .body(Map.of("mode", "RATE_LIMIT_429", "signatureValid", verified));
        }

        if (activeConfig.mode() == SandboxMode.ERROR_500) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("mode", "ERROR_500", "signatureValid", verified));
        }

        return ResponseEntity.ok(Map.of("mode", "OK_200", "signatureValid", verified));
    }

    private boolean verifyIncomingSignature(String tsHeader, String sigHeader, String body, Instant now) {
        if (tsHeader == null || sigHeader == null) {
            return false;
        }
        long epochSeconds;
        try {
            epochSeconds = Long.parseLong(tsHeader.trim());
        } catch (NumberFormatException ex) {
            return false;
        }
        return endpointAdapter.findActiveByTargetUrl(properties.sandbox().receiveUrl())
                .map(ep -> signatureService.verify(
                        ep.signingSecret(), epochSeconds, body, sigHeader, now.getEpochSecond(), REPLAY_WINDOW_SECONDS))
                .orElse(false);
    }

    private static int statusForMode(SandboxMode mode) {
        return switch (mode) {
            case OK_200 -> 200;
            case ERROR_500 -> 500;
            case RATE_LIMIT_429 -> 429;
            case TIMEOUT -> 504;
        };
    }

    private static void simulateDelay(long delayMs) {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
