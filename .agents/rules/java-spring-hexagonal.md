---
trigger: always_on
description: >-
  Invariantes obligatorias del monorepo HookRelay: Java 21, Spring Boot 3.x,
  Maven Wrapper, Arquitectura Hexagonal estricta, Flyway con ddl-auto=validate,
  RestClient con timeouts explícitos y tests reales con Testcontainers y WireMock.
---

# Reglas de Arquitectura y Calidad — HookRelay

Estas invariantes aplican a todo el código del monorepo (`event-api`, `delivery-worker` y `web-dashboard`).

## 1. Runtime, Build y Stack Moderno
- **Java 21**: usar `records` para DTOs, comandos, eventos y value objects inmutables; habilitar Virtual Threads (`spring.threads.virtual.enabled=true`) para cargas I/O-bound.
- **Maven Wrapper obligatorio**: ejecutar siempre `./mvnw` (Linux/macOS/CI) o `.\mvnw.cmd` (Windows) desde la raíz o el módulo correspondiente. No asumir Maven global instalado.
- **Cero legado de Spring Boot 2**:
  - Prohibido `javax.*` (usar `jakarta.*`).
  - Prohibido `WebSecurityConfigurerAdapter` (usar `SecurityFilterChain` con Spring Security 6 Lambda DSL).
  - Prohibido `RestTemplate` (usar `RestClient` de Spring Framework 6.1+).
- **Consulta actualizada vía Context7**: antes de configurar Spring Boot 3.x, Spring Security 6, Spring Kafka (`@RetryableTopic` / `@DltHandler`), Testcontainers o Angular 19, verificar la API vigente vía Context7 para evitar sintaxis deprecada.

## 2. Arquitectura Hexagonal (Ports & Adapters)
Aplica estrictamente a `event-api` y `delivery-worker`:
- **`domain/` (núcleo puro)**:
  - Contiene entidades de dominio, value objects, máquinas de estado, firma HMAC-SHA256, política de reintentos/backoff, reglas de idempotencia y excepciones de dominio.
  - **PROHIBIDO** cualquier import de `org.springframework.*`, `jakarta.persistence.*`, `org.hibernate.*`, `org.apache.kafka.*` o `com.fasterxml.jackson.*` dentro de `domain/`.
- **`application/`**:
  - Contiene casos de uso y puertos (`port/in`, `port/out`). Depende únicamente de `domain/`.
- **`infrastructure/`**:
  - Adaptadores de entrada (`adapter/in/web`, `adapter/in/messaging`) y de salida (`adapter/out/persistence`, `adapter/out/messaging`, `adapter/out/http`), más `config/`.
  - Las entidades JPA (`@Entity`) residen solo en `infrastructure/adapter/out/persistence` y nunca se exponen en respuestas REST ni se filtran al dominio.
  - Todos los endpoints REST validan DTOs con Bean Validation (`jakarta.validation.*`) y delegan errores a `@RestControllerAdvice` devolviendo RFC 7807 (`ProblemDetail`).

## 3. Persistencia, Flyway y Prevención de N+1
- **Flyway es la única fuente de verdad del esquema SQL**: todo cambio de base de datos se crea como migración SQL versionada en `event-api/src/main/resources/db/migration/V{n}__{descripcion}.sql`.
- **`spring.jpa.hibernate.ddl-auto=validate`** es obligatorio en todos los perfiles (`default`, `dev`, `test`, `prod`). Prohibido `update`, `create` o `create-drop`.
- En `delivery-worker`: `spring.flyway.enabled=false` (el esquema lo gestiona `event-api`) manteniendo `spring.jpa.hibernate.ddl-auto=validate`.
- **Idempotencia, Soft-Delete, Optimistic Locking y Transactional Outbox**:
  - La ingesta de eventos garantiza idempotencia mediante índice único en PostgreSQL (`idempotency_key`).
  - Los endpoints de webhook usan soft-delete (`deleted_at TIMESTAMPTZ`) para preservar integridad referencial (FK) e historial de auditoría.
  - `webhook_deliveries` incluye columna `version BIGINT NOT NULL DEFAULT 0` con `@Version` en JPA para bloqueo optimista.
  - El `delivery-worker` debe ser idempotente ante redeliveries de Kafka (si la entrega ya está en `SUCCEEDED`, no vuelve a disparar la petición HTTP) y en los replays `attempt_number` en `delivery_attempts` sigue incrementando sin sobrescribir intentos previos.
  - Los eventos a publicar en Kafka se escriben en `outbox_events` dentro de la misma transacción que los datos de negocio y se leen con `FOR UPDATE SKIP LOCKED`.
- **Seguridad de secretos**:
  - `signing_secret` solo se devuelve en claro en `POST /api/v1/endpoints` y `POST /api/v1/endpoints/{id}/rotate-secret`; nunca en respuestas `GET` ni `PATCH`.
- **Prevención explícita de N+1**:
  - Prohibido `FetchType.EAGER` en relaciones.
  - Los listados paginados deben ejecutarse con proyecciones DTO o consultas explícitas sin `JOIN FETCH` sobre colecciones `@OneToMany` (evitando paginación en memoria de Hibernate).

## 4. Entregas HTTP, Seguridad y Resiliencia
- **`RestClient` con timeouts estrictos**: configurar explícitamente `connectTimeout` y `readTimeout` (no usar cliente HTTP sin timeouts).
- **Firma HMAC-SHA256**: firmar siempre `<timestamp>.<raw_payload>` con el secreto del destino y enviar `X-HookRelay-Timestamp` y `X-HookRelay-Signature: v1=<hex>` para prevenir replay attacks. Preservar el payload textual exacto (no re-serializar con `JSONB`).
- **Clasificación de errores**:
  - Reintentables (`5xx`, `429`, `408`, timeouts, errores de conexión) -> `@RetryableTopic` con backoff exponencial -> DLT (`-dlt`).
  - No reintentables (`4xx` excepto `429`/`408`) -> estado terminal `FAILED_PERMANENT` sin consumir reintentos.

## 5. Testing y Verificación
- **TDD en slices verticales pequeños**: escribir el test que falla antes de la implementación en cada slice.
- **Tests unitarios (`*Test.java`)**: sin contexto de Spring, rápidos, con JUnit 5 + Mockito sobre `domain/` y `application/`.
- **Tests de integración (`*IT.java`)**: contra PostgreSQL real y Apache Kafka real mediante **Testcontainers** (`@ServiceConnection`). **PROHIBIDO H2** o bases de datos en memoria.
- **Tests HTTP deterministas**: simular respuestas `200`, `400`, `429`, `500` y timeouts con **WireMock**.
- Antes de cerrar cualquier fase, ejecutar la verificación real del stack (skill `verify-stack`) y comprobar salida exitosa sin errores.

## 6. Alcance v1 (Sobriedad)
- No introducir Redis, Kubernetes, Zookeeper ni Schema Registry/Avro.
- Evitar abstracciones vacías o sobreingeniería; cada clase y decisión debe ser defendible con claridad en una entrevista técnica.
