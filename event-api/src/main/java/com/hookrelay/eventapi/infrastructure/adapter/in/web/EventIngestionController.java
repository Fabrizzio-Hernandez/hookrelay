package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventCommand;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase.IngestEventResult;
import com.hookrelay.eventapi.domain.exception.DomainValidationException;
import com.hookrelay.eventapi.infrastructure.config.OpenApiConfig;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/events")
@SecurityRequirement(name = OpenApiConfig.API_KEY_AUTH)
@Tag(name = "Event Ingestion", description = "Idempotent webhook event ingestion backed by Transactional Outbox")
public class EventIngestionController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    private final IngestEventUseCase ingestEventUseCase;
    private final ObjectMapper objectMapper;
    private final Counter ingestedCounter;

    public EventIngestionController(
            IngestEventUseCase ingestEventUseCase,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry
    ) {
        this.ingestEventUseCase = ingestEventUseCase;
        this.objectMapper = objectMapper;
        this.ingestedCounter = Counter.builder("hookrelay.events.ingested")
                .description("Total webhook events accepted by event-api")
                .register(meterRegistry);
    }

    @PostMapping
    @Operation(summary = "Ingest a webhook event idempotently and enqueue deliveries via Transactional Outbox")
    public ResponseEntity<IngestEventResponse> ingest(
            @RequestHeader(IDEMPOTENCY_KEY_HEADER) String idempotencyKey,
            @Valid @RequestBody IngestEventRequest request
    ) {
        String rawPayload = serializePayload(request.payload());
        IngestEventResult result = ingestEventUseCase.ingest(new IngestEventCommand(
                idempotencyKey,
                request.eventType(),
                rawPayload
        ));

        if (!result.idempotentReplay()) {
            ingestedCounter.increment();
        }

        HttpStatus status = result.idempotentReplay() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(new IngestEventResponse(
                result.eventId(),
                result.idempotencyKey(),
                result.eventType(),
                result.deliveriesCreated(),
                result.idempotentReplay(),
                "ACCEPTED"
        ));
    }

    private String serializePayload(JsonNode payload) {
        if (payload == null || payload.isNull()) {
            throw new DomainValidationException("Event payload must be a non-null JSON value");
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new DomainValidationException("Invalid JSON payload: " + ex.getMessage());
        }
    }

    public record IngestEventRequest(
            @NotBlank @Size(max = 100) String eventType,
            @NotNull JsonNode payload
    ) {
    }

    public record IngestEventResponse(
            UUID eventId,
            String idempotencyKey,
            String eventType,
            int deliveriesCreated,
            boolean idempotentReplay,
            String status
    ) {
    }
}
