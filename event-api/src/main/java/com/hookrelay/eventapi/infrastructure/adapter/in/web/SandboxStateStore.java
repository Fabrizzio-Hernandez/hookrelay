package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.hookrelay.eventapi.infrastructure.config.HookRelayProperties;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class SandboxStateStore {

    public enum SandboxMode {
        OK_200,
        ERROR_500,
        RATE_LIMIT_429,
        TIMEOUT
    }

    public record SandboxConfig(SandboxMode mode, long timeoutDelayMs) {
    }

    public record ReceivedWebhookRecord(
            UUID id,
            Instant receivedAt,
            String deliveryId,
            String eventId,
            String timestampHeader,
            String signatureHeader,
            boolean signatureValid,
            String payload,
            SandboxMode appliedMode,
            int respondedStatus
    ) {
    }

    private final AtomicReference<SandboxConfig> config =
            new AtomicReference<>(new SandboxConfig(SandboxMode.OK_200, 6500L));
    private final Deque<ReceivedWebhookRecord> received = new ConcurrentLinkedDeque<>();
    private final int maxStored;

    public SandboxStateStore(HookRelayProperties properties) {
        this.maxStored = Math.max(properties.sandbox().maxStoredRequests(), 10);
    }

    public SandboxConfig currentConfig() {
        return config.get();
    }

    public SandboxConfig updateConfig(SandboxMode mode, Long timeoutDelayMs) {
        long delay = timeoutDelayMs != null ? Math.min(Math.max(timeoutDelayMs, 500L), 30_000L) : config.get().timeoutDelayMs();
        SandboxConfig updated = new SandboxConfig(mode, delay);
        config.set(updated);
        return updated;
    }

    public void record(ReceivedWebhookRecord entry) {
        received.addFirst(entry);
        while (received.size() > maxStored) {
            received.pollLast();
        }
    }

    public List<ReceivedWebhookRecord> listReceived() {
        return new ArrayList<>(received);
    }

    public void clearReceived() {
        received.clear();
    }
}
