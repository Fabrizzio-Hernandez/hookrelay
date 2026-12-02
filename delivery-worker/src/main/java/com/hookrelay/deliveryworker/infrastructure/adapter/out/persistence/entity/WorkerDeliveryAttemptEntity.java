package com.hookrelay.deliveryworker.infrastructure.adapter.out.persistence.entity;

import com.hookrelay.deliveryworker.domain.model.AttemptOutcome;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "delivery_attempts")
public class WorkerDeliveryAttemptEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "delivery_id", nullable = false, updatable = false)
    private UUID deliveryId;

    @Column(name = "attempt_number", nullable = false, updatable = false)
    private int attemptNumber;

    @Column(name = "request_timestamp", nullable = false, updatable = false)
    private long requestTimestamp;

    @Column(name = "signature_header", nullable = false, length = 128, updatable = false)
    private String signatureHeader;

    @Column(name = "http_status", updatable = false)
    private Integer httpStatus;

    @Column(name = "response_body_snippet", length = 1000, updatable = false)
    private String responseBodySnippet;

    @Column(name = "error_message", length = 500, updatable = false)
    private String errorMessage;

    @Column(name = "duration_ms", nullable = false, updatable = false)
    private long durationMs;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 32, updatable = false)
    private AttemptOutcome outcome;

    @Column(name = "attempted_at", nullable = false, updatable = false)
    private Instant attemptedAt;

    protected WorkerDeliveryAttemptEntity() {
    }

    public WorkerDeliveryAttemptEntity(
            UUID id,
            UUID deliveryId,
            int attemptNumber,
            long requestTimestamp,
            String signatureHeader,
            Integer httpStatus,
            String responseBodySnippet,
            String errorMessage,
            long durationMs,
            AttemptOutcome outcome,
            Instant attemptedAt
    ) {
        this.id = id;
        this.deliveryId = deliveryId;
        this.attemptNumber = attemptNumber;
        this.requestTimestamp = requestTimestamp;
        this.signatureHeader = signatureHeader;
        this.httpStatus = httpStatus;
        this.responseBodySnippet = responseBodySnippet;
        this.errorMessage = errorMessage;
        this.durationMs = durationMs;
        this.outcome = outcome;
        this.attemptedAt = attemptedAt;
    }
}
