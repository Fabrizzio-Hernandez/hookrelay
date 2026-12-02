-- HookRelay v1 Initial Schema (managed exclusively by Flyway in event-api)

-- 1. Webhook destinations / subscriptions (soft-delete preserves FK & audit history)
CREATE TABLE webhook_endpoints (
    id              UUID PRIMARY KEY,
    name            VARCHAR(120)  NOT NULL,
    target_url      VARCHAR(2048) NOT NULL,
    signing_secret  VARCHAR(128)  NOT NULL,
    event_types     VARCHAR(500)  NOT NULL DEFAULT '*',
    enabled         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    deleted_at      TIMESTAMPTZ
);

CREATE INDEX idx_webhook_endpoints_active
    ON webhook_endpoints (created_at DESC)
    WHERE deleted_at IS NULL;

-- 2. Ingested events (database-enforced idempotency; TEXT preserves exact raw JSON for HMAC)
CREATE TABLE webhook_events (
    id               UUID PRIMARY KEY,
    idempotency_key  VARCHAR(128) NOT NULL,
    event_type       VARCHAR(100) NOT NULL,
    payload          TEXT         NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_webhook_events_idempotency_key UNIQUE (idempotency_key)
);

-- 3. Individual deliveries (one per event x subscribed endpoint; optimistic locking via version)
CREATE TABLE webhook_deliveries (
    id                UUID PRIMARY KEY,
    event_id          UUID        NOT NULL REFERENCES webhook_events(id),
    endpoint_id       UUID        NOT NULL REFERENCES webhook_endpoints(id),
    status            VARCHAR(32) NOT NULL,
    attempt_count     INT         NOT NULL DEFAULT 0,
    max_attempts      INT         NOT NULL DEFAULT 5,
    last_http_status  INT,
    last_error        VARCHAR(500),
    next_attempt_at   TIMESTAMPTZ,
    version           BIGINT      NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_delivery_event_endpoint UNIQUE (event_id, endpoint_id)
);

CREATE INDEX idx_deliveries_status_created   ON webhook_deliveries (status, created_at DESC);
CREATE INDEX idx_deliveries_endpoint_created ON webhook_deliveries (endpoint_id, created_at DESC);
CREATE INDEX idx_deliveries_event_id         ON webhook_deliveries (event_id);

-- 4. Append-only audit log of HTTP delivery attempts (attempt_number increments monotonically across replays)
CREATE TABLE delivery_attempts (
    id                     UUID PRIMARY KEY,
    delivery_id            UUID         NOT NULL REFERENCES webhook_deliveries(id),
    attempt_number         INT          NOT NULL,
    request_timestamp      BIGINT       NOT NULL,
    signature_header       VARCHAR(128) NOT NULL,
    http_status            INT,
    response_body_snippet  VARCHAR(1000),
    error_message          VARCHAR(500),
    duration_ms            BIGINT       NOT NULL,
    outcome                VARCHAR(32)  NOT NULL,
    attempted_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_delivery_attempt_number UNIQUE (delivery_id, attempt_number)
);

CREATE INDEX idx_attempts_delivery_num ON delivery_attempts (delivery_id, attempt_number DESC);

-- 5. Transactional Outbox Pattern (polled with FOR UPDATE SKIP LOCKED)
CREATE TABLE outbox_events (
    id              UUID PRIMARY KEY,
    aggregate_type  VARCHAR(64)  NOT NULL,
    aggregate_id    UUID         NOT NULL,
    topic           VARCHAR(128) NOT NULL,
    partition_key   VARCHAR(128) NOT NULL,
    payload         TEXT         NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    retry_count     INT          NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    published_at    TIMESTAMPTZ
);

CREATE INDEX idx_outbox_pending
    ON outbox_events (created_at ASC)
    WHERE status = 'PENDING';
