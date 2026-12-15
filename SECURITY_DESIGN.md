# FinFlow – Security & Compliance Design

**Security Principles:** Defense in Depth, Least Privilege, Zero Secrets in Code/Logs, Immutable Auditability.

---

## 1. Authentication & Token Architecture

1. **Password Hashing:** `auth-service` hashes passwords with **BCrypt** (strength `12`) or **Argon2id** (`Spring Security Argon2PasswordEncoder`). Plaintext passwords are never logged, cached, or serialized.
2. **Asymmetric JWT (RS256):**
   - `auth-service` signs access tokens (`15 min` TTL) using an RSA-2048/4096 private key (loaded via environment/KMS/volume, never committed to Git; auto-generated ephemeral dev keypair allowed only in `local`/`test` profiles).
   - Public keys are published at `GET /.well-known/jwks.json`.
   - `api-gateway` AND every downstream resource server validate signatures against the JWKS public key (so downstream services remain protected even if called internally).
   - JWT claims: `sub` (userId UUID), `email`, `roles`, `jti` (unique token UUID), `iat`, `exp`, `iss` (`finflow-auth`).
3. **Refresh Token Rotation & Revocation:**
   - Refresh tokens (`7 day` TTL) are cryptographically random opaque tokens stored in `auth_db.refresh_tokens` as **SHA-256 hashes**.
   - Every `/refresh` call revokes the old refresh token and issues a new pair; reuse of an already-revoked refresh token revokes the entire token family for that user (replay detection).
   - `/logout` writes `revoked:jti:{jti}` into Redis with TTL = remaining access token lifetime; `api-gateway` rejects any token whose `jti` is present in Redis.

---

## 2. Authorization (RBAC + Resource Ownership)

| Role | Capabilities |
|---|---|
| `ROLE_CUSTOMER` | View personal profile; create/view/cancel/refund own payments; create/view own ledger accounts & entries; view own notifications. |
| `ROLE_MERCHANT` | View merchant profile; initiate merchant payments; view merchant transactions & analytics; view own ledger entries. |
| `ROLE_FRAUD_ANALYST` | View flagged/platform-wide transactions; investigate suspicious activity; review fraud scores & mark investigation outcomes (`APPROVE` / `REJECT`). |
| `ROLE_ADMIN` | View system statistics; manage users & merchants (status/roles); view platform-wide transactions; review audit logs; trigger reconciliation & sandbox deposits. |

- **Object-Level Authorization (BOLA Prevention):** Every `payment-service` and `ledger-service` endpoint verifies `resource.ownerId == jwt.sub` unless the caller holds `ROLE_ADMIN` or (for read/fraud-review endpoints) `ROLE_FRAUD_ANALYST`.

---

## 3. Financial & API Hardening

1. **Rate Limiting:** Redis token-bucket rate limiter on `api-gateway` per client IP (auth endpoints) and per authenticated `sub` (financial endpoints) to mitigate credential stuffing and payment flooding.
2. **Input Validation & Strict Serialization:** Jakarta Bean Validation (`@Valid`, `@NotNull`, `@DecimalMin`, `@Pattern`) on all DTOs; unknown JSON properties ignored or rejected explicitly; `BigDecimal` validated for currency-specific decimal scale.
3. **Sensitive Data & Logging Policy:**
   - Never log passwords, JWTs, refresh tokens, private keys, or full PII (`email` masked in audit logs where needed, `clientIp` stored as salted/SHA-256 hash in `fraud_db`).
   - Structured JSON logs include `correlationId`, `service`, `userId` (UUID only), `paymentId`, and sanitized error codes.
4. **HTTP Security Headers (at `api-gateway`):**
   - `X-Content-Type-Options: nosniff`
   - `X-Frame-Options: DENY`
   - `Referrer-Policy: no-referrer`
   - `Content-Security-Policy`
   - Strict CORS allowlist (`http://localhost:5173` in local dev; explicit origin in production).
5. **Database Least Privilege:** Each service connects with its own PostgreSQL role limited to its own database; `ledger_db.journal_entries` and `payment_db.payment_status_history` disallow `UPDATE`/`DELETE`.
6. **Secrets Management:**
   - Local dev uses `.env` (gitignored) loaded from `.env.example` placeholders.
   - AWS production uses **AWS Secrets Manager** / **SSM Parameter Store** injected via IAM task roles—zero hardcoded credentials in Dockerfiles, `application.yml`, or Git.
