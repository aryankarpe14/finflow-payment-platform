# FinFlow – System Architecture

**Version:** 1.0.0  
**Status:** Proposed for Architectural Review (No Business Logic Implemented Yet)  
**Target Runtime:** Java 21 LTS, Spring Boot `4.2.0` (Spring Framework 7.1), Spring Cloud `2026.0.0`, PostgreSQL 17 (containerized on `5433`), Redis 7, Apache Kafka (KRaft mode), React + TypeScript + Vite + Tailwind CSS.

---

## 1. Architectural Overview & Technology Stack

FinFlow is an event-driven, Saga-orchestrated, double-entry payment processing platform with AI-assisted fraud scoring and full observability.

| Layer | Technology | Rationale |
|---|---|---|
| **API Edge / Gateway** | Spring Cloud Gateway (Reactive WebFlux) | Centralized JWT validation, Redis rate limiting, correlation ID injection, routing, circuit breaking |
| **Microservices** | Java 21 LTS + Spring Boot `4.2.0` + Spring Cloud `2026.0.0` | Virtual threads, modern `RestClient`, native HTTP/Observability, active GA support |
| **Persistence & Migrations** | PostgreSQL 17 + Flyway (`spring-boot-starter-flyway`) | ACID serializable/row-locked ledger integrity, isolated DBs & roles per service |
| **Caching, Locks & Rate Limits** | Redis 7 (`spring-boot-starter-data-redis`) | Distributed idempotency locks, JTI revocation denylist, fraud velocity counters, gateway rate limits |
| **Event Backbone** | Apache Kafka (KRaft mode, no ZooKeeper) | Durable partitioned event streaming, Saga coordination, retries + DLQ, lower RAM footprint |
| **Frontend** | React 19 + TypeScript + Vite + Tailwind CSS | Fast SPA dashboard for payments, ledger explorer, fraud review, and system health |
| **Observability** | Micrometer + Prometheus + Grafana + OpenTelemetry / `X-Correlation-Id` | End-to-end distributed tracing, JVM/HTTP/Kafka/Saga metrics |
| **Containerization** | Docker + Docker Compose V2 | Reproducible local stack with bounded memory limits (`15.74 GB` host) |

---

## 2. High-Level Architecture Diagram

```mermaid
flowchart TB
    User["React + TypeScript SPA<br/>(Vite / Tailwind :5173)"]

    subgraph Edge["Edge Layer"]
        GW["api-gateway<br/>(Spring Cloud Gateway :8080)"]
    end

    subgraph Core["Spring Boot Microservices"]
        AUTH["auth-service (:8081)<br/>RS256 JWT, RBAC, Users"]
        PAY["payment-service (:8082)<br/>Saga Orchestrator, Idempotency,<br/>Simulated PSP, Outbox"]
        LEDGER["ledger-service (:8083)<br/>Accounts, Double-Entry Journal,<br/>Holds, Settlement, Refunds"]
        FRAUD["fraud-service (:8084)<br/>AI/ML Risk Scoring, Velocity Rules,<br/>Explainable Reason Codes"]
        NOTIF["notification-service (:8085)<br/>Audit Alerts, Webhooks/Email Sim"]
    end

    subgraph Data["Data & Messaging Infrastructure"]
        PG[("PostgreSQL 17 (:5433)<br/>auth_db | payment_db | ledger_db<br/>fraud_db | notification_db")]
        REDIS[("Redis 7 (:6379)<br/>Rate Limits, JTI Denylist,<br/>Idempotency, Velocity")]
        KAFKA["Apache Kafka KRaft (:9092)<br/>Topics + Retry + DLQ"]
    end

    subgraph Obs["Observability Stack"]
        PROM["Prometheus (:9090)"]
        GRAF["Grafana (:3000)"]
    end

    User -->|"HTTPS / REST + JWT + Idempotency-Key"| GW
    GW --> AUTH
    GW --> PAY
    GW --> LEDGER
    GW --> FRAUD
    GW --> NOTIF

    GW -.->|"Rate Limit / JTI Denylist"| REDIS
    AUTH --> PG
    AUTH -.->|"Revoke JTI"| REDIS
    PAY --> PG
    PAY -.->|"Idempotency Lock"| REDIS
    LEDGER --> PG
    FRAUD --> PG
    FRAUD -.->|"Velocity Windows"| REDIS
    NOTIF --> PG

    PAY <-->|"Saga Events / Outbox"| KAFKA
    FRAUD <-->|"Fraud Check Events"| KAFKA
    LEDGER <-->|"Reserve / Post / Reverse Events"| KAFKA
    KAFKA -->|"Domain Events"| NOTIF

    GW -.->|"/actuator/prometheus"| PROM
    Core -.->|"/actuator/prometheus"| PROM
    PROM --> GRAF
```

---

## 3. Service Responsibilities & Ownership

Every service owns its own PostgreSQL database and dedicated database role; **cross-service database access is strictly prohibited**.

| Service | Port | Database / Role | Primary Responsibilities |
|---|---|---|---|
| **api-gateway** | `8080` | None (stateless + Redis) | Single ingress; JWT signature & JTI denylist check; Redis token-bucket rate limiting; `X-Correlation-Id` injection; route-level circuit breakers; CORS & security headers. |
| **auth-service** | `8081` | `auth_db` / `finflow_auth` | Registration, Argon2id/BCrypt password hashing, RS256 JWT issuance + JWKS (`/.well-known/jwks.json`), refresh token rotation, logout revocation in Redis, RBAC management. |
| **payment-service** | `8082` | `payment_db` / `finflow_payment` | Payment & refund lifecycle orchestration (Saga), `Idempotency-Key` enforcement, state machine validation, simulated `PaymentProvider` adapter, transactional outbox publisher, payment audit log. |
| **ledger-service** | `8083` | `ledger_db` / `finflow_ledger` | Ledger account management (Customer/Merchant `LIABILITY`, `SYSTEM_PSP_CLEARING`, `SYSTEM_FEE_REVENUE`), fund holds/reservations, **immutable double-entry journal postings**, balance invariants (`SUM(debits) == SUM(credits)`), refunds/reversals, reconciliation reports. |
| **fraud-service** | `8084` | `fraud_db` / `finflow_fraud` | Real-time & event-driven fraud risk evaluation (0–100 score), Redis sliding-window velocity checks, local statistical/ML weighted scoring model (zero paid external APIs), deterministic reason codes, manual analyst review override (`APPROVE` / `REJECT`). |
| **notification-service** | `8085` | `notification_db` / `finflow_notification` | Consumes lifecycle & fraud events from Kafka, persists immutable notification/delivery records, simulates email/webhook dispatch with retry & DLQ handling. |

---

## 4. Payment Transaction Lifecycle & State Machine

### 4.1 Lifecycle States

- **Normal flow:** `INITIATED` → `PENDING` → `PROCESSING` → `COMPLETED`
- **Terminal exception states:** `FAILED`, `REJECTED`, `CANCELLED`
- **Refund flow:** `COMPLETED` → `REFUND_PENDING` → `REFUNDED` (or compensation back to `COMPLETED` if PSP refund fails prior to settlement)

```mermaid
stateDiagram-v2
    [*] --> INITIATED : Payment created (Idempotency verified)

    INITIATED --> PENDING : Outbox published & Fraud/Hold Saga started
    INITIATED --> REJECTED : Fraud score >= REJECT threshold
    INITIATED --> CANCELLED : Caller cancels before processing

    PENDING --> PROCESSING : Fraud approved & Ledger hold reserved
    PENDING --> REJECTED : Fraud review rejected
    PENDING --> FAILED : Ledger hold failed (insufficient funds / timeout)
    PENDING --> CANCELLED : Caller cancels before PSP capture

    PROCESSING --> COMPLETED : Simulated PSP captured & Ledger posted
    PROCESSING --> FAILED : Simulated PSP declined/errored (Ledger hold released)

    COMPLETED --> REFUND_PENDING : Validated refund initiated
    REFUND_PENDING --> REFUNDED : PSP refund + Ledger reversal posted
    REFUND_PENDING --> COMPLETED : PSP refund failed safely (Refund aborted)
```

### 4.2 Allowed State Transitions Matrix

| From State | Allowed Next States | Trigger / Guard |
|---|---|---|
| `INITIATED` | `PENDING`, `REJECTED`, `CANCELLED` | Fraud check dispatched (`PENDING`), synchronous pre-screen block (`REJECTED`), or user cancellation (`CANCELLED`). |
| `PENDING` | `PROCESSING`, `REJECTED`, `FAILED`, `CANCELLED` | Fraud approved + ledger hold confirmed (`PROCESSING`); fraud rejected (`REJECTED`); insufficient funds / hold timeout (`FAILED`); user cancel (`CANCELLED`). |
| `PROCESSING` | `COMPLETED`, `FAILED` | Simulated PSP capture succeeded + ledger settled (`COMPLETED`); PSP declined/timeout after retries (`FAILED` + compensating hold release). |
| `COMPLETED` | `REFUND_PENDING` | Refund request passes cumulative amount check (`refund_amount <= captured - already_refunded`). |
| `REFUND_PENDING` | `REFUNDED`, `COMPLETED` | PSP refund + ledger reversal posted (`REFUNDED`); PSP refund failed cleanly (`COMPLETED` with failure reason logged). |
| `FAILED`, `REJECTED`, `CANCELLED`, `REFUNDED` | *(Terminal — none)* | Any attempted transition throws `InvalidStateTransitionException` (`HTTP 409 Conflict`). |

---

## 5. Simulated Payment Provider Interface (`PaymentProvider`)

`payment-service` abstracts external PSP integration behind a clean domain interface so tests and local dev never hit external paid networks:

```java
public interface PaymentProvider {
    ProviderAuthorizationResult authorizeAndCapture(ProviderPaymentRequest request);
    ProviderRefundResult refund(ProviderRefundRequest request);
}
```

- **Default Dev/Test Adapter (`SimulatedPaymentProvider`):** Deterministic behavior driven by explicit test rules/headers or amount cents endings (e.g., `.00`–`.89` succeeds, `.91` simulates `INSUFFICIENT_FUNDS`, `.92` simulates `CARD_DECLINED`, `.99` simulates transient `GATEWAY_TIMEOUT` to exercise retries & circuit breakers), plus configurable artificial latency.
- **Fault Tolerance:** Wrapped in Resilience4j `@CircuitBreaker` + `@Retry` (transient failures only) + `@TimeLimiter` / `RestClient` timeouts.

---

## 6. Distributed System Design

### 6.1 Event-Driven Saga Pattern (Orchestrated by `payment-service`)

FinFlow uses an **Orchestrated Saga** where `payment-service` acts as the Saga coordinator, communicating asynchronously with `fraud-service` and `ledger-service` via Kafka commands/replies (backed by the **Transactional Outbox**):

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant GW as api-gateway
    participant PAY as payment-service
    participant FRD as fraud-service
    participant LDG as ledger-service
    participant PSP as Simulated PSP
    participant NTF as notification-service

    C->>GW: POST /api/v1/payments (Idempotency-Key)
    GW->>PAY: Forward + JWT + X-Correlation-Id
    PAY->>PAY: Save Payment(INITIATED) + Outbox(payment.initiated)
    PAY-->>C: 202 Accepted (paymentId, INITIATED)

    PAY->>FRD: Kafka: finflow.fraud.check-requested.v1
    FRD->>FRD: Score risk + Redis velocity + persist evaluation
    FRD-->>PAY: Kafka: finflow.fraud.decision-recorded.v1 (APPROVE)

    PAY->>LDG: Kafka: finflow.ledger.reserve-requested.v1
    LDG->>LDG: Lock source account row, verify available balance, create HOLD
    LDG-->>PAY: Kafka: finflow.ledger.funds-reserved.v1
    PAY->>PAY: Transition PENDING -> PROCESSING

    PAY->>PSP: authorizeAndCapture(paymentId, amount, currency)
    alt PSP Capture Succeeded
        PSP-->>PAY: CAPTURED (providerRef)
        PAY->>LDG: Kafka: finflow.ledger.settlement-requested.v1
        LDG->>LDG: Post balanced DEBIT/CREDIT entries + release HOLD
        LDG-->>PAY: Kafka: finflow.ledger.entries-posted.v1
        PAY->>PAY: Transition PROCESSING -> COMPLETED
        PAY->>NTF: Kafka: finflow.payment.completed.v1
    else PSP Failed / Declined
        PSP-->>PAY: FAILED (reason)
        PAY->>LDG: Kafka: finflow.ledger.hold-release-requested.v1
        LDG-->>PAY: Kafka: finflow.ledger.hold-released.v1
        PAY->>PAY: Transition PROCESSING -> FAILED
        PAY->>NTF: Kafka: finflow.payment.failed.v1
    end
```

### 6.2 Compensating Transactions

| Failure Point | Compensation Action |
|---|---|
| Fraud `REJECT` after `INITIATED` | Transition payment `INITIATED/PENDING` → `REJECTED`; no ledger hold needed (or release if parallel hold was acquired). |
| Ledger `INSUFFICIENT_FUNDS` | Transition payment `PENDING` → `FAILED`; emit `finflow.payment.failed.v1`. |
| Simulated PSP Decline / Timeout after hold | Emit `finflow.ledger.hold-release-requested.v1` to release reserved funds; transition `PROCESSING` → `FAILED`. |
| Ledger settlement failure after PSP capture (rare infra fault) | Retry with exponential backoff; if exhausted, route to `finflow.ledger.settlement-requested.v1.dlq` and flag payment for reconciliation without losing captured funds. |
| Refund fails at PSP before money returns | Revert `REFUND_PENDING` → `COMPLETED`, emit `finflow.payment.refund-failed.v1`, no ledger reversal posted. |

### 6.3 Transactional Outbox & Idempotent Consumers

1. **Outbox Write:** Every state change and outgoing event is inserted into the service's local `outbox_events` table **in the same ACID PostgreSQL transaction** as the domain entity update.
2. **Outbox Relay:** A scheduled `@Scheduled` / polling publisher (with `FOR UPDATE SKIP LOCKED` batching) publishes unpublished rows to Kafka and marks `published_at_utc`.
3. **Consumer Idempotency:** Every Kafka consumer records `event_id` in a local `processed_events` table (`PRIMARY KEY (event_id, consumer_group)`) inside the same DB transaction as its domain write. Duplicate deliveries are safely acked and ignored.

### 6.4 API Idempotency Strategy

- Mutating endpoints require `Idempotency-Key` header.
- Fast path checks Redis (`SET idemp:{userId}:{key} IN_PROGRESS NX EX 30`).
- Durable store in `payment_db.idempotency_records` holds `(idempotency_key, user_id, request_hash, http_status, response_json, expires_at)`.
- Reusing the same key with a **different** canonical request SHA-256 hash returns `409 Conflict`.

### 6.5 Retry, Backoff, Dead-Letter Queues (DLQ) & Circuit Breakers

- **Kafka Retries:** Non-blocking / `@RetryableTopic` with 3 attempts (`1s`, `5s`, `25s` exponential backoff with jitter), then routed to `<topic>.dlq`.
- **Non-Retryable Exceptions:** Deserialization errors, schema validation errors, and terminal state conflicts bypass retries and move straight to `.dlq` with diagnostic headers (`x-exception-message`, `x-original-topic`, `x-correlation-id`).
- **Circuit Breaker:** Resilience4j configured at `api-gateway` (per downstream service route) and inside `payment-service` (around `PaymentProvider`), with `slidingWindowSize=20`, `failureRateThreshold=50%`, `waitDurationInOpenState=15s`.

### 6.6 Event Versioning & Distributed Tracing

- **Event Versioning:** Topic names carry major versions (`finflow.payment.completed.v1`), and event envelopes include `eventVersion` (`"1.0"`). Additive optional fields remain backward-compatible; breaking payload changes introduce `.v2` topics.
- **Distributed Tracing:** `api-gateway` generates or propagates `X-Correlation-Id` (UUID) and W3C `traceparent` headers. Every REST response echoes `X-Correlation-Id`, every Kafka message header carries `X-Correlation-Id` and `X-Causation-Id`, and Logback MDC logs `[service, traceId, correlationId]` cleanly without PII/secrets.

### 6.7 Database Transactions & Concurrency Controls

- **Optimistic Locking:** `@Version` column on `payments`, `ledger_accounts`, and `fraud_evaluations`.
- **Pessimistic Locking for Balances:** `ledger-service` acquires `SELECT ... FOR UPDATE` in deterministic `account_id` ascending order (`min(id)` first) to prevent deadlocks and race conditions during simultaneous debits/holds.

---

## 7. Contradictions & Missing Requirements Resolved

1. **6-Service Scope vs. Account Service Placeholder:** Module 1 specifies 6 microservices (without a separate `account-service`). Resolution: `ledger-service` owns ledger accounts and double-entry postings; `auth-service` owns user identities. `.env.example` aligned to ports `8080`–`8085`.
2. **PostgreSQL Isolation vs. Port `5432` Conflict:** Local PostgreSQL 18 occupies `5432`. Resolution: **Option B** — containerized PostgreSQL 17 on host port `5433` hosting 5 isolated databases (`auth_db`, `payment_db`, `ledger_db`, `fraud_db`, `notification_db`) with 5 least-privilege roles.
3. **AI-Assisted Fraud Without Paid APIs:** Resolution: `fraud-service` implements a local, deterministic + statistical/ML-weighted scoring model (with offline Python training scripts for reproducible weights) plus Redis velocity tracking—zero paid AI API calls.
4. **Funding Source for Sandbox Double-Entry Balances:** Resolution: Explicit `SYSTEM_PSP_CLEARING` deposit endpoint (`ADMIN`/sandbox funding) creates balanced entries so wallet balances are always backed by double-entry history.
5. **Memory Efficiency on `15.74 GB` Host:** Resolution: Kafka in KRaft mode (no ZooKeeper), bounded JVM `-Xmx` per container in Docker Compose.
