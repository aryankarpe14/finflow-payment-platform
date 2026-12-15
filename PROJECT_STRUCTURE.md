# FinFlow – Project Structure & Build Layout

**Build System:** Apache Maven `3.9.12` (Multi-module reactor + Maven Wrapper `./mvnw` / `mvnw.cmd`)  
**Java Baseline:** Eclipse Temurin JDK `21.0.13.1` LTS  
**Backend Stack:** Spring Boot `4.2.0` + Spring Cloud `2026.0.0` (verified GA compatibility; fallback pin `4.1.3` + `2025.1.5` if needed during Maven resolution)  
**Frontend Stack:** React + TypeScript + Vite + Tailwind CSS (`Node v24.16.0`, `npm 11.13.0`)

---

## 1. Repository Directory Layout

```text
finflow-payment-platform/
├── .env.example
├── .gitignore
├── ARCHITECTURE.md
├── DATABASE_DESIGN.md
├── API_CONTRACTS.md
├── EVENT_CATALOG.md
├── SECURITY_DESIGN.md
├── PROJECT_STRUCTURE.md
├── TASK_TRACKER.md
├── DEVELOPMENT_STATE.md
├── ENVIRONMENT_REPORT.md
├── pom.xml                                  # Parent Maven BOM & module aggregator
├── mvnw / mvnw.cmd / .mvn/                  # Maven Wrapper
│
├── libs/
│   └── finflow-common/                      # Shared stateless contracts ONLY (no DB/business logic)
│       ├── pom.xml
│       └── src/main/java/com/finflow/common/
│           ├── error/                       # ApiErrorResponse, FinFlowException hierarchy
│           ├── event/                       # EventEnvelope, Kafka topic constants
│           ├── money/                       # MoneyUtils, CurrencyScale, RoundingMode.HALF_EVEN
│           └── tracing/                     # CorrelationIdConstants, MDC helpers
│
├── services/
│   ├── api-gateway/                         # Port 8080 (Spring Cloud Gateway WebFlux + Redis)
│   ├── auth-service/                        # Port 8081 (RS256 JWT, JWKS, Users, RBAC, Flyway)
│   ├── payment-service/                     # Port 8082 (Saga Orchestrator, Outbox, Simulated PSP)
│   ├── ledger-service/                      # Port 8083 (Accounts, Double-Entry Journal, Holds)
│   ├── fraud-service/                       # Port 8084 (AI/ML Risk Scoring, Redis Velocity)
│   └── notification-service/                # Port 8085 (Kafka Notification Consumer, Delivery Log)
│
├── ml/
│   └── fraud-model/                         # Offline Python 3.12 training script + exported risk weights JSON
│
├── frontend/                                # Port 5173 (React + TypeScript + Vite + Tailwind CSS)
│   ├── package.json
│   ├── tsconfig.json
│   ├── vite.config.ts
│   └── src/
│       ├── api/                             # Typed API client + JWT refresh interceptor
│       ├── components/                      # Reusable UI components
│       ├── pages/                           # Dashboard, Payments, Ledger, Fraud Review, Auth
│       └── store/                           # Auth & app state
│
├── infra/
│   ├── docker-compose.yml                   # Postgres (5433:5432), Redis (6379), Kafka KRaft (9092), Prometheus (9090), Grafana (3000)
│   ├── postgres/init/                       # Creates 5 isolated DBs & 5 least-privilege roles
│   ├── prometheus/prometheus.yml            # Scrape targets for gateway & microservices
│   ├── grafana/provisioning/                # Datasources & FinFlow dashboards
│   └── aws/                                 # Terraform / ECS Fargate / RDS / MSK deployment docs & templates
│
└── docs/                                    # Runbooks, load-test notes, and operational guides
```

---

## 2. Standard Microservice Internal Layout

Each stateful service (`auth-service`, `payment-service`, `ledger-service`, `fraud-service`, `notification-service`) follows clean layered architecture:

```text
services/<service-name>/
├── pom.xml
├── Dockerfile
└── src/
    ├── main/
    │   ├── java/com/finflow/<service>/
    │   │   ├── Application.java
    │   │   ├── config/                      # Security, Kafka, Redis, OpenAPI, Resilience4j config
    │   │   ├── controller/                  # REST endpoints + @RestControllerAdvice
    │   │   ├── dto/                         # Request/Response records with Jakarta validation
    │   │   ├── domain/                      # Entities, Value Objects, State Machine, Domain Exceptions
    │   │   ├── repository/                  # Spring Data JPA repositories
    │   │   ├── service/                     # Application services, Outbox, Idempotency
    │   │   └── messaging/                   # Kafka producers & idempotent consumers
    │   └── resources/
    │       ├── application.yml
    │       └── db/migration/                # Flyway SQL migrations (V1__, V2__, ...)
    └── test/
        └── java/com/finflow/<service>/
            ├── unit/                        # JUnit 5 + Mockito unit tests
            └── integration/                 # @SpringBootTest + Testcontainers integration tests
```

---

## 3. Port Allocation Map

| Component | Host Port | Container Port | Notes |
|---|---|---|---|
| `frontend` (Vite dev / Nginx) | `5173` | `5173` | React SPA |
| `api-gateway` | `8080` | `8080` | Single external API entrypoint |
| `auth-service` | `8081` | `8081` | Auth & JWKS |
| `payment-service` | `8082` | `8082` | Payments & Saga |
| `ledger-service` | `8083` | `8083` | Double-entry ledger |
| `fraud-service` | `8084` | `8084` | AI/ML fraud risk |
| `notification-service` | `8085` | `8085` | Notifications |
| `postgres` (Option B) | `5433` | `5432` | Avoids local PostgreSQL 18 on `5432` |
| `redis` | `6379` | `6379` | Rate limit, JTI denylist, velocity, locks |
| `kafka` (KRaft) | `9092` | `9092` | External/host broker listener |
| `prometheus` | `9090` | `9090` | Metrics scrape |
| `grafana` | `3000` | `3000` | Dashboards |
