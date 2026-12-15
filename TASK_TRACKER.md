# FinFlow – Master Task Tracker

| Module | Name | Status | Acceptance Criteria |
|---|---|---|---|
| **Module 0** | Environment Audit & Setup | **Completed** | `ENVIRONMENT_REPORT.md` & `.env.example` created; JDK 21, Maven 3.9.12, Node 24.16, Docker 29.10.1, Compose v5.8.1, AWS CLI 2.43.7 verified; Option B (`5433`) selected. |
| **Module 1** | Architecture & Project Foundation | **Completed** | All 7 architecture docs + `DEVELOPMENT_STATE.md` created, contradictions resolved, and architecture approved. |
| **Module 2** | Local Infrastructure & Backend Microservices Foundation | **Completed** | Docker Compose stack (`postgres` `5433`, `redis` `6379`, `kafka` KRaft `9092`, `prometheus` `9090`, `grafana` `3000`) healthy; Maven reactor (`finflow-common` + 6 services) compiled and passed `17/17` unit & Testcontainers integration tests. |
| **Module 3** | Authentication & RBAC (`auth-service`, `api-gateway`, Resource Servers) | **Completed** | Four roles (`CUSTOMER`, `MERCHANT`, `ADMIN`, `FRAUD_ANALYST`) enforced across HTTP + `@PreAuthorize`; RS256 JWT + JWKS, BCrypt-12, refresh token rotation + reuse family revocation, Redis JTI logout denylist, 5-attempt brute-force lockout, IP rate limiting, audit logs, and user data isolation verified (`22/22` tests passing). |
| **Module 4** | `ledger-service` (Double-Entry Core, Holds, Settlements, Refunds, Reconciliation) | **Pending** | Account creation, sandbox deposits, balance holds/releases, double-entry postings, refunds, reversals, reconciliation reports, concurrency & negative tests passing. |
| **Module 5** | `ledger-service` | **Pending** | Double-entry accounts, holds, settlements, refunds, reversals, PostgreSQL zero-sum trigger, immutability enforcement, reconciliation endpoint, concurrency tests passing. |
| **Module 6** | `fraud-service` + Offline ML Model | **Pending** | Python-trained risk weights + Spring Boot scorer, Redis sliding-window velocity, Kafka check/decision flow, manual review override, negative & integration tests passing. |
| **Module 7** | `payment-service` (Saga & Outbox & Simulated PSP) | **Pending** | Full state machine, `Idempotency-Key` enforcement, transactional outbox relay, Saga orchestration, compensating hold releases, refunds, full test suite passing. |
| **Module 8** | `notification-service` | **Pending** | Idempotent Kafka consumers, retry + DLQ handling, notification history API, unit + integration tests passing. |
| **Module 9** | Frontend (`React + TypeScript + Vite + Tailwind`) | **Pending** | Auth flow, payment creation & live status timeline, ledger account & journal explorer, fraud review console, Vitest/component tests passing. |
| **Module 10** | Observability, E2E Verification & AWS Deployment | **Pending** | Prometheus scrape + Grafana dashboards verified, end-to-end Saga integration tests passing, AWS ECS/RDS/MSK deployment guide & IaC templates verified. |
