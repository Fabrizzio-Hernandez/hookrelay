# HookRelay

[![CI](https://github.com/Fabrizzio-Hernandez/hookrelay/actions/workflows/ci.yml/badge.svg)](https://github.com/Fabrizzio-Hernandez/hookrelay/actions/workflows/ci.yml)
[![Java 21](https://img.shields.io/badge/Java-21%20%28Virtual%20Threads%29-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot 3.4](https://img.shields.io/badge/Spring%20Boot-3.4.5-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Apache Kafka 3.9](https://img.shields.io/badge/Apache%20Kafka-3.9%20KRaft-231F20?logo=apachekafka&logoColor=white)](https://kafka.apache.org/)
[![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Angular 19](https://img.shields.io/badge/Angular-19-DD0031?logo=angular&logoColor=white)](https://angular.dev/)
[![Docker Compose](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)](docker-compose.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

**HookRelay** is a reliable webhook ingestion, HMAC-SHA256 signing, exponential-retry, dead-lettering, and manual-replay engine built as a clean monorepo with **Java 21 / Spring Boot 3.4**, **Apache Kafka (KRaft)**, **PostgreSQL 16 + Flyway**, and an **Angular 19 + Tailwind CSS** operator console with a built-in interactive fault-injection sandbox.

---

## Architecture

```mermaid
flowchart LR
    Producer["Event Producer"] -->|"POST /api/v1/events<br/>X-API-Key + Idempotency-Key"| EventAPI["event-api :8080<br/>Spring Boot 3.4 (Hexagonal)"]

    EventAPI -->|"Single ACID Tx:<br/>events + deliveries + outbox_events"| PG[("PostgreSQL 16<br/>Flyway V1")]
    EventAPI -->|"Outbox Relay<br/>FOR UPDATE SKIP LOCKED"| Kafka[["Apache Kafka 3.9 (KRaft)<br/>webhooks.deliveries<br/>-retry-0..3 / -dlt"]]

    Kafka -->|"@RetryableTopic + @DltHandler"| Worker["delivery-worker :8081<br/>Virtual Threads + RestClient"]
    Worker -->|"Short Tx: load & record<br/>delivery_attempts (@Version)"| PG
    Worker -->|"POST JSON + X-HookRelay-Signature<br/>(HMAC-SHA256, Redirect.NEVER)"| Target["Consumer Target /<br/>Built-in Sandbox<br/>/api/v1/sandbox/receive"]

    Operator["Operator Browser"] -->|"HTTP :4200"| Dashboard["web-dashboard<br/>Angular 19 + Nginx Reverse Proxy"]
    Dashboard -->|"JWT Bearer /api/v1/**"| EventAPI
```

### Monorepo Modules

| Module | Stack | Responsibility |
| --- | --- | --- |
| [`event-api`](event-api) | Java 21, Spring Boot 3.4, Spring Security 6, Flyway, Springdoc OpenAPI | Endpoint CRUD, secret rotation, idempotent event ingestion (`X-API-Key`), Transactional Outbox relay, delivery inspection/replay API (JWT), and built-in sandbox receiver/controls. |
| [`delivery-worker`](delivery-worker) | Java 21 (Virtual Threads), Spring Kafka, `RestClient`, Micrometer | Consumes delivery jobs, signs raw payloads with HMAC-SHA256, dispatches bounded HTTP requests, classifies retryable vs permanent failures, manages `@RetryableTopic` backoff & DLT, and records append-only `delivery_attempts`. |
| [`web-dashboard`](web-dashboard) | Angular 19 (Standalone, Signals, `OnPush`), Tailwind CSS v4, Nginx | Operator console for JWT login, live delivery metrics & attempt timelines, manual replay, endpoint/secret management, and the interactive fault-injection sandbox. |

---

## Key Engineering Decisions

- **Strict Hexagonal Architecture (`domain/` Purity):** Both `event-api` and `delivery-worker` isolate business logic (state transitions, HMAC signing/verification, retry classification, idempotency rules) inside `domain/` with **zero framework imports** (`org.springframework.*`, `jakarta.persistence.*`, `org.hibernate.*`, `org.apache.kafka.*`, `com.fasterxml.jackson.*`). Purity is enforced automatically in CI.
- **Transactional Outbox with Partial Index & `FOR UPDATE SKIP LOCKED`:** Event ingestion and manual replays persist business rows and `outbox_events` inside the same PostgreSQL transaction, eliminating dual-write drift between PostgreSQL and Kafka. The relay polls using a partial index (`idx_outbox_pending WHERE status = 'PENDING'`) and `FOR UPDATE SKIP LOCKED` so multiple `event-api` replicas can relay concurrently without lock contention or duplicate dispatch.
- **`payload TEXT` Instead of `JSONB` for Deterministic HMAC-SHA256:** PostgreSQL `JSONB` normalizes whitespace and reorders object keys, which would break signature verification across retries and replays. Storing the verbatim body as `TEXT` guarantees deterministic signing of `<unix_timestamp>.<raw_payload>` (`X-HookRelay-Timestamp` + `X-HookRelay-Signature: v1=<hex>`) with a replay-protection window.
- **Short Transactions + Virtual Threads + Hardened `RestClient`:** Outbound HTTP calls **never execute inside `@Transactional`**, preventing slow webhook receivers from holding JDBC connections. `delivery-worker` enables Java 21 Virtual Threads (`spring.threads.virtual.enabled=true`) and configures `RestClient` with `JdkClientHttpRequestFactory`, explicit connect (`3s`) and read (`5s`) timeouts, `HttpClient.Redirect.NEVER` (preventing redirect-based SSRF), and a bounded 1 KB response snippet reader (`max-response-snippet-chars: 1000`).
- **Explicit N+1 Prevention Verified with Hibernate Statistics:** All JPA associations avoid `FetchType.EAGER`, and paginated delivery views use explicit DTO projections rather than collection `JOIN FETCH` (which triggers in-memory pagination in Hibernate). Integration tests enable `hibernate.generate_statistics=true` to assert bounded query counts.
- **Concurrency, Soft-Delete & At-Least-Once Idempotency:**
  - `webhook_events.idempotency_key` is enforced via a `UNIQUE` constraint at the database level.
  - `webhook_endpoints` uses soft-delete (`deleted_at TIMESTAMPTZ`) to preserve foreign-key integrity and delivery audit trails; plaintext `signingSecret` is returned **only** on `POST /api/v1/endpoints` and `POST /api/v1/endpoints/{id}/rotate-secret`.
  - `webhook_deliveries` uses optimistic locking (`version BIGINT` / `@Version`).
  - `delivery-worker` is idempotent against Kafka *at-least-once* redeliveries (already-`SUCCEEDED` deliveries are skipped), and manual replays keep `delivery_attempts.attempt_number` strictly monotonic (`UNIQUE (delivery_id, attempt_number)`) without overwriting historical attempts.
- **Pragmatic Shared PostgreSQL Schema Ownership:** In v1, `event-api` is the single schema owner via Flyway (`spring.flyway.enabled=true`), while `delivery-worker` runs with `spring.flyway.enabled=false` and `spring.jpa.hibernate.ddl-auto=validate` against the same PostgreSQL database. Both services enforce `ddl-auto=validate` across every profile so schema drift fails fast at startup.

---

## Quick Start (60-Second Live Demo)

### Prerequisites
- Docker Desktop / Docker Engine with `docker compose`

### 1. Start the full stack
```bash
docker compose up --build
```

| Service | URL | Notes |
| --- | --- | --- |
| **Web Dashboard** | http://localhost:4200 | Angular 19 SPA + Nginx reverse proxy for `/api/` & `/swagger-ui.html` |
| **Swagger UI (OpenAPI)** | http://localhost:8080/swagger-ui.html | Also proxied at http://localhost:4200/swagger-ui.html |
| **Event API Health** | http://localhost:8080/actuator/health | Default API Key: `hr_dev_api_key_change_me` |
| **Delivery Worker Health** | http://localhost:8081/actuator/health | Exposes Micrometer & Prometheus metrics |

### 2. Reproduce the Full Retry -> DLT -> Replay Flow
1. **Sign in:** Open http://localhost:4200, click **"Usar credenciales demo"** (`admin` / `hookrelay`), and sign in.
2. **Bootstrap & inject faults (`ERROR_500`):** Go to **Sandbox**, click **Bootstrap / Verify Sandbox Endpoint** (registers `http://event-api:8080/api/v1/sandbox/receive` in one click), select **500 Server Error (`ERROR_500`)**, and click **Fire Test Event**.
3. **Watch exponential backoff -> DLT:** Open **Deliveries**, toggle **Auto-refresh (2s): ON**, and click the new delivery. Observe attempts `#1..#5` execute via Kafka retry topics (`2s -> 4s -> 8s -> 16s`) until the delivery lands in **`DEAD_LETTERED`**. Return to **Sandbox** to inspect the received headers (`X-HookRelay-Signature`, `X-HookRelay-Timestamp`) with a green **`✓ HMAC Valid`** badge.
4. **Recover & Replay:** Switch the Sandbox mode back to **200 OK (`OK_200`)**, return to **Deliveries**, and click **Replay** on the dead-lettered delivery. Watch attempt **`#6`** succeed monotonically and transition the delivery to **`SUCCEEDED`**.

---

## API Overview

| Auth | Method & Path | Description |
| --- | --- | --- |
| Public | `POST /api/v1/auth/login` | Issues a stateless HS256 JWT Bearer token |
| `X-API-Key` | `POST /api/v1/events` | Idempotent event ingestion (`Idempotency-Key` header required) |
| Bearer JWT | `GET/POST /api/v1/endpoints`, `PATCH/DELETE /api/v1/endpoints/{id}` | Manage webhook targets (soft-delete preserves history) |
| Bearer JWT | `POST /api/v1/endpoints/{id}/rotate-secret` | Rotates HMAC secret (plaintext returned once) |
| Bearer JWT | `GET /api/v1/deliveries`, `GET /api/v1/deliveries/{id}` | Paginated DTO list + full payload and attempt timeline |
| Bearer JWT | `POST /api/v1/deliveries/{id}/replay` | Re-queues delivery via Transactional Outbox |
| Bearer JWT | `GET /api/v1/metrics/summary` | Real-time delivery counts grouped by status |
| Bearer JWT | `POST /api/v1/sandbox/bootstrap`, `PUT /api/v1/sandbox/config`, `POST /api/v1/sandbox/trigger`, `GET/DELETE /api/v1/sandbox/requests` | Built-in fault-injection sandbox controls |
| Public | `POST /api/v1/sandbox/receive` | Built-in webhook receiver verifying HMAC signatures |

---

## Development & Testing

### Backend (Java 21 + Maven Wrapper)
```bash
# Fast unit tests only (JUnit 5 + Mockito, no Docker required)
./mvnw test            # Windows PowerShell: .\mvnw.cmd test

# Full verification: unit + integration tests (Testcontainers PostgreSQL 16 & Kafka 3.9 + WireMock)
./mvnw verify          # Windows PowerShell: .\mvnw.cmd verify
```

### Frontend (`web-dashboard`, Node 22 + Angular 19)
```bash
cd web-dashboard
npm ci --loglevel=error --no-progress
npm run build --loglevel=error --no-progress
npx ng test --watch=false --browsers=ChromeHeadless
```

> On Windows PowerShell, use `npm.cmd` and `npx.cmd` if ExecutionPolicy blocks `.ps1` shims (e.g., `npx.cmd ng test --watch=false --browsers=ChromeHeadless`).

### Infrastructure Validation
```bash
docker compose config --quiet
docker compose build
```

---

## License

Released under the [MIT License](LICENSE).

