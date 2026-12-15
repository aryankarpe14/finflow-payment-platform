# FinFlow – Database Design & Migration Strategy

**Database Engine:** PostgreSQL 17 (Containerized on host port `5433`, internal `5432`)  
**Migration Tool:** Flyway (`spring-boot-starter-flyway` + `flyway-database-postgresql`)  
**Timestamp Standard:** All temporal columns use `TIMESTAMPTZ` stored in UTC (`TZ=UTC`).  
**Monetary Standard:** All monetary amounts use `NUMERIC(19, 4)` paired with explicit ISO-4217 `CHAR(3)` currency codes. Floating-point types (`REAL`, `DOUBLE PRECISION`) are strictly forbidden.

---

## 1. Database Ownership & Isolation

| Microservice | Database | Role | Flyway Location |
|---|---|---|---|
| `auth-service` | `auth_db` | `finflow_auth` | `classpath:db/migration` |
| `payment-service` | `payment_db` | `finflow_payment` | `classpath:db/migration` |
| `ledger-service` | `ledger_db` | `finflow_ledger` | `classpath:db/migration` |
| `fraud-service` | `fraud_db` | `finflow_fraud` | `classpath:db/migration` |
| `notification-service` | `notification_db` | `finflow_notification` | `classpath:db/migration` |

Each role has privileges **only** on its own database and schema. No cross-database foreign keys or queries exist.

---

## 2. Entity-Relationship Diagrams

### 2.1 `auth_db` (`auth-service`)

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : has
    USERS ||--o{ REFRESH_TOKENS : owns
    USERS ||--o{ AUTH_AUDIT_LOGS : generates

    USERS {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar status
        timestamptz created_at_utc
        timestamptz updated_at_utc
        bigint version
    }
    USER_ROLES {
        uuid user_id PK,FK
        varchar role PK
    }
    REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK
        timestamptz expires_at_utc
        timestamptz revoked_at_utc
        timestamptz created_at_utc
    }
    AUTH_AUDIT_LOGS {
        uuid id PK
        uuid user_id
        varchar action
        varchar ip_address
        varchar outcome
        timestamptz occurred_at_utc
    }
```

### 2.2 `payment_db` (`payment-service`)

```mermaid
erDiagram
    PAYMENTS ||--o{ PAYMENT_STATUS_HISTORY : records
    PAYMENTS ||--o{ PAYMENT_REFUNDS : has
    PAYMENTS ||--o{ OUTBOX_EVENTS : emits

    PAYMENTS {
        uuid id PK
        uuid payer_user_id
        uuid payee_account_id
        uuid source_account_id
        numeric amount
        char currency
        varchar status
        varchar provider_reference
        varchar failure_code
        varchar idempotency_key UK
        varchar correlation_id
        bigint version
        timestamptz created_at_utc
        timestamptz updated_at_utc
    }
    PAYMENT_STATUS_HISTORY {
        uuid id PK
        uuid payment_id FK
        varchar from_status
        varchar to_status
        varchar reason
        varchar actor
        timestamptz transitioned_at_utc
    }
    PAYMENT_REFUNDS {
        uuid id PK
        uuid payment_id FK
        numeric amount
        char currency
        varchar status
        varchar reason
        varchar provider_refund_ref
        varchar idempotency_key UK
        bigint version
        timestamptz created_at_utc
        timestamptz updated_at_utc
    }
    IDEMPOTENCY_RECORDS {
        uuid id PK
        varchar idempotency_key
        uuid user_id
        varchar endpoint
        varchar request_hash
        int http_status
        jsonb response_payload
        timestamptz expires_at_utc
        timestamptz created_at_utc
    }
    OUTBOX_EVENTS {
        uuid id PK
        varchar aggregate_type
        varchar aggregate_id
        varchar topic
        varchar event_type
        varchar event_version
        jsonb payload
        varchar correlation_id
        timestamptz created_at_utc
        timestamptz published_at_utc
    }
    PROCESSED_EVENTS {
        uuid event_id PK
        varchar consumer_group PK
        timestamptz processed_at_utc
    }
```

### 2.3 `ledger_db` (`ledger-service`)

```mermaid
erDiagram
    LEDGER_ACCOUNTS ||--o{ JOURNAL_ENTRIES : posts
    LEDGER_ACCOUNTS ||--o{ LEDGER_HOLDS : reserves
    LEDGER_TRANSACTIONS ||--|{ JOURNAL_ENTRIES : contains
    LEDGER_TRANSACTIONS ||--o{ OUTBOX_EVENTS : emits

    LEDGER_ACCOUNTS {
        uuid id PK
        uuid owner_user_id
        varchar account_code UK
        varchar account_type
        char currency
        numeric posted_balance
        numeric held_balance
        varchar status
        bigint version
        timestamptz created_at_utc
        timestamptz updated_at_utc
    }
    LEDGER_TRANSACTIONS {
        uuid id PK
        uuid payment_id
        varchar transaction_type
        varchar idempotency_key UK
        varchar description
        char currency
        numeric total_amount
        uuid reverses_tx_id FK
        timestamptz posted_at_utc
    }
    JOURNAL_ENTRIES {
        uuid id PK
        uuid transaction_id FK
        uuid account_id FK
        varchar entry_type
        numeric amount
        char currency
        numeric balance_after
        timestamptz created_at_utc
    }
    LEDGER_HOLDS {
        uuid id PK
        uuid payment_id UK
        uuid account_id FK
        numeric amount
        char currency
        varchar status
        timestamptz expires_at_utc
        timestamptz created_at_utc
        timestamptz updated_at_utc
    }
    RECONCILIATION_REPORTS {
        uuid id PK
        date report_date
        char currency
        numeric total_debits
        numeric total_credits
        boolean balanced
        int discrepancy_count
        timestamptz generated_at_utc
    }
```

### 2.4 `fraud_db` (`fraud-service`) & `notification_db` (`notification-service`)

```mermaid
erDiagram
    FRAUD_EVALUATIONS ||--o{ FRAUD_RULE_HITS : triggers

    FRAUD_EVALUATIONS {
        uuid id PK
        uuid payment_id UK
        uuid user_id
        numeric amount
        char currency
        int risk_score
        varchar decision
        varchar model_version
        jsonb feature_snapshot
        varchar reviewed_by
        timestamptz evaluated_at_utc
        timestamptz reviewed_at_utc
    }
    FRAUD_RULE_HITS {
        uuid id PK
        uuid evaluation_id FK
        varchar rule_code
        int score_delta
        varchar explanation
    }
    NOTIFICATIONS {
        uuid id PK
        uuid recipient_user_id
        uuid payment_id
        varchar channel
        varchar event_type
        varchar subject
        text body
        varchar status
        int attempt_count
        timestamptz created_at_utc
        timestamptz sent_at_utc
    }
```

---

## 3. Detailed Table Specifications, Constraints & Indexes

### 3.1 `auth_db`
- **`users`**:
  - PK: `id` (`UUID`).
  - Unique: `uq_users_email` on `LOWER(email)` (functional unique index).
  - Check: `status IN ('ACTIVE', 'LOCKED', 'DISABLED')`.
- **`user_roles`**:
  - Composite PK: `(user_id, role)`. FK `user_id -> users(id) ON DELETE CASCADE`.
  - Check: `role IN ('ROLE_CUSTOMER', 'ROLE_MERCHANT', 'ROLE_ADMIN', 'ROLE_FRAUD_ANALYST')`.
- **`refresh_tokens`**:
  - PK: `id`. Unique: `token_hash` (`VARCHAR(64)` SHA-256 hex). Tracks `family_id` and `replaced_by_token_id` for rotation replay detection.
  - Index: `idx_refresh_tokens_user_id` on `(user_id, revoked_at_utc)` and `idx_refresh_tokens_family` on `(family_id)`.
- **`auth_audit_logs`**:
  - Append-only; Index: `idx_auth_audit_user_time` on `(user_id, occurred_at_utc DESC)`.

### 3.2 `payment_db`
- **`payments`**:
  - PK: `id` (`UUID`).
  - Unique: `uq_payments_idempotency` on `(payer_user_id, idempotency_key)`.
  - Check constraints: `amount > 0`, `status IN ('INITIATED','PENDING','PROCESSING','COMPLETED','FAILED','REJECTED','CANCELLED','REFUND_PENDING','REFUNDED')`.
  - Indexes: `idx_payments_payer_created` on `(payer_user_id, created_at_utc DESC)`, `idx_payments_status_updated` on `(status, updated_at_utc)`.
- **`payment_status_history`**:
  - Append-only audit log of every transition; FK `payment_id -> payments(id)`.
  - Index: `idx_payment_history_pid` on `(payment_id, transitioned_at_utc ASC)`.
- **`payment_refunds`**:
  - PK: `id`, FK `payment_id -> payments(id)`.
  - Unique: `uq_refunds_idempotency` on `(payment_id, idempotency_key)`.
  - Check: `amount > 0`, `status IN ('REFUND_PENDING', 'REFUNDED', 'FAILED')`.
- **`idempotency_records`**:
  - Unique: `uq_idempotency_scope` on `(user_id, endpoint, idempotency_key)`.
  - Index: `idx_idempotency_expires` on `(expires_at_utc)`.
- **`outbox_events`** (present in `payment_db`, `ledger_db`, `fraud_db`):
  - Partial index: `idx_outbox_unpublished` on `(created_at_utc) WHERE published_at_utc IS NULL` for fast relay polling.
- **`processed_events`** (present in `payment_db`, `ledger_db`, `fraud_db`, `notification_db`):
  - Composite PK: `(event_id, consumer_group)`.

### 3.3 `ledger_db` (Immutable Double-Entry Ledger)
- **`ledger_accounts`**:
  - PK: `id` (`UUID`).
  - Unique: `uq_ledger_account_code` on `(account_code)`, plus `uq_owner_type_currency` on `(owner_user_id, account_type, currency)` where `owner_user_id IS NOT NULL`.
  - Check constraints: `account_type IN ('ASSET', 'LIABILITY', 'REVENUE', 'CLEARING')`, `held_balance >= 0`, `status IN ('ACTIVE', 'FROZEN', 'CLOSED')`, and for customer `LIABILITY` accounts `posted_balance >= held_balance`.
- **`ledger_transactions`**:
  - PK: `id` (`UUID`).
  - Unique: `uq_ledger_tx_idempotency` on `(idempotency_key)`.
  - Check: `total_amount > 0`, `transaction_type IN ('DEPOSIT', 'PAYMENT_SETTLEMENT', 'FEE_CAPTURE', 'REFUND', 'REVERSAL')`.
  - Index: `idx_ledger_tx_payment` on `(payment_id)`.
- **`journal_entries`**:
  - **Immutable:** No `UPDATE` or `DELETE` permitted by application role (`finflow_ledger` has `INSERT, SELECT` only on `journal_entries` and `ledger_transactions`—enforced at both app and PostgreSQL `REVOKE UPDATE, DELETE` level in migration!).
  - FK `transaction_id -> ledger_transactions(id)`, `account_id -> ledger_accounts(id)`.
  - Check: `entry_type IN ('DEBIT', 'CREDIT')`, `amount > 0`.
  - Index: `idx_journal_account_time` on `(account_id, created_at_utc DESC)`, `idx_journal_tx` on `(transaction_id)`.
- **`ledger_holds`**:
  - PK: `id`, Unique: `uq_hold_payment` on `(payment_id)`.
  - Check: `amount > 0`, `status IN ('ACTIVE', 'CAPTURED', 'RELEASED', 'EXPIRED')`.
- **`reconciliation_reports`**:
  - Unique: `(report_date, currency)`.

### 3.4 `fraud_db` & `notification_db`
- **`fraud_evaluations`**:
  - Unique: `uq_fraud_payment` on `(payment_id)`.
  - Check: `risk_score BETWEEN 0 AND 100`, `decision IN ('APPROVE', 'REVIEW', 'REJECT')`.
  - Index: `idx_fraud_user_time` on `(user_id, evaluated_at_utc DESC)`.
- **`notifications`**:
  - Check: `status IN ('PENDING', 'SENT', 'FAILED')`.
  - Index: `idx_notifications_recipient` on `(recipient_user_id, created_at_utc DESC)`.

---

## 4. Database Invariants & Flyway Strategy

1. **Double-Entry Zero-Sum Invariant:** Every `ledger_transactions` commit inserts at least two `journal_entries` rows where `SUM(CASE WHEN entry_type='DEBIT' THEN amount ELSE 0 END) = SUM(CASE WHEN entry_type='CREDIT' THEN amount ELSE 0 END)`. Verified at application domain layer AND enforced with a PostgreSQL `CONSTRAINT TRIGGER` (`DEFERRABLE INITIALLY DEFERRED`) on `journal_entries` / `ledger_transactions`!
2. **Immutability Enforcement:** Flyway migrations revoke `UPDATE` and `DELETE` on `journal_entries`, `ledger_transactions`, `payment_status_history`, and `auth_audit_logs` (or enforce via `BEFORE UPDATE OR DELETE` trigger raising an exception).
3. **Flyway Naming:** `V1__init_schema.sql`, `V2__immutability_and_triggers.sql`, `V3__seed_system_accounts.sql` (ledger system accounts only). `spring.jpa.hibernate.ddl-auto=validate` in all environments.
