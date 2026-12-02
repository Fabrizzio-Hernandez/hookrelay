package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.hookrelay.eventapi.application.port.in.QueryDeliveryUseCase;
import com.hookrelay.eventapi.application.port.in.ReplayDeliveryUseCase;
import com.hookrelay.eventapi.domain.model.DeliveryDetailView;
import com.hookrelay.eventapi.domain.model.DeliveryMetricsSummary;
import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.DeliverySummaryView;
import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookDelivery;
import com.hookrelay.eventapi.infrastructure.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Deliveries & Metrics", description = "Paginated delivery inspection, attempt history, manual replay, and summary metrics")
public class DeliveryController {

    private final QueryDeliveryUseCase queryDeliveryUseCase;
    private final ReplayDeliveryUseCase replayDeliveryUseCase;

    public DeliveryController(
            QueryDeliveryUseCase queryDeliveryUseCase,
            ReplayDeliveryUseCase replayDeliveryUseCase
    ) {
        this.queryDeliveryUseCase = queryDeliveryUseCase;
        this.replayDeliveryUseCase = replayDeliveryUseCase;
    }

    @GetMapping("/deliveries")
    @Operation(summary = "List deliveries with pagination and optional status/endpoint filter (N+1-free DTO projection)")
    public PageResult<DeliverySummaryView> listDeliveries(
            @RequestParam(required = false) DeliveryStatus status,
            @RequestParam(required = false) UUID endpointId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int clampedSize = Math.min(Math.max(size, 1), 100);
        return queryDeliveryUseCase.listDeliveries(status, endpointId, Math.max(page, 0), clampedSize);
    }

    @GetMapping("/deliveries/{id}")
    @Operation(summary = "Inspect delivery detail, raw payload, and full attempt history")
    public DeliveryDetailView getDeliveryDetail(@PathVariable UUID id) {
        return queryDeliveryUseCase.getDeliveryDetail(id);
    }

    @PostMapping("/deliveries/{id}/replay")
    @Operation(summary = "Manually replay a delivery via Transactional Outbox (keeps attempt_number monotonic)")
    public ResponseEntity<ReplayDeliveryResponse> replayDelivery(@PathVariable UUID id) {
        WebhookDelivery replayed = replayDeliveryUseCase.replay(id);
        return ResponseEntity.accepted().body(new ReplayDeliveryResponse(
                replayed.id(),
                replayed.status(),
                replayed.attemptCount(),
                replayed.maxAttempts(),
                replayed.updatedAt()
        ));
    }

    @GetMapping("/metrics/summary")
    @Operation(summary = "Return aggregated delivery counts by status")
    public DeliveryMetricsSummary getMetricsSummary() {
        return queryDeliveryUseCase.getMetricsSummary();
    }

    public record ReplayDeliveryResponse(
            UUID deliveryId,
            DeliveryStatus status,
            int attemptCount,
            int maxAttempts,
            Instant updatedAt
    ) {
    }
}
