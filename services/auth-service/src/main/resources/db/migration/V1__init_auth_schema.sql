CREATE TABLE users (
    id              UUID PRIMARY KEY,
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    full_name       VARCHAR(150) NOT NULL,
    status          VARCHAR(24)  NOT NULL CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED')),
    created_at_utc  TIMESTAMPTZ  NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    updated_at_utc  TIMESTAMPTZ  NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    version         BIGINT       NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX uq_users_email ON users (LOWER(email));

CREATE TABLE user_roles (
    user_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role    VARCHAR(32) NOT NULL CHECK (role IN ('ROLE_USER', 'ROLE_MERCHANT', 'ROLE_ADMIN', 'ROLE_AUDITOR')),
    PRIMARY KEY (user_id, role)
);

CREATE TABLE refresh_tokens (
    id              UUID PRIMARY KEY,
    user_id         UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash      VARCHAR(64) NOT NULL UNIQUE,
    expires_at_utc  TIMESTAMPTZ NOT NULL,
    revoked_at_utc  TIMESTAMPTZ,
    created_at_utc  TIMESTAMPTZ NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC')
);

CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id, revoked_at_utc);

CREATE TABLE auth_audit_logs (
    id              UUID PRIMARY KEY,
    user_id         UUID,
    action          VARCHAR(64) NOT NULL,
    ip_address      VARCHAR(64),
    outcome         VARCHAR(32) NOT NULL,
    occurred_at_utc TIMESTAMPTZ NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC')
);

CREATE INDEX idx_auth_audit_user_time ON auth_audit_logs (user_id, occurred_at_utc DESC);
