CREATE TABLE payments (
    id                 UUID           PRIMARY KEY,
    payer_user_id      UUID           NOT NULL,
    source_account_id  UUID           NOT NULL,
    payee_account_id   UUID           NOT NULL,
    amount             NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency           CHAR(3)        NOT NULL,
    status             VARCHAR(24)    NOT NULL CHECK (status IN (
        'INITIATED', 'PENDING', 'PROCESSING', 'COMPLETED',
        'FAILED', 'REJECTED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED'
    )),
    provider_reference VARCHAR(128),
    failure_code       VARCHAR(64),
    idempotency_key    VARCHAR(128)   NOT NULL,
    correlation_id     VARCHAR(64),
    version            BIGINT         NOT NULL DEFAULT 0,
    created_at_utc     TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    updated_at_utc     TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    CONSTRAINT uq_payments_idempotency UNIQUE (payer_user_id, idempotency_key),
    CONSTRAINT chk_distinct_accounts CHECK (source_account_id <> payee_account_id)
);

CREATE INDEX idx_payments_payer_created ON payments (payer_user_id, created_at_utc DESC);
CREATE INDEX idx_payments_status_updated ON payments (status, updated_at_utc);

CREATE TABLE payment_status_history (
    id                  UUID        PRIMARY KEY,
    payment_id          UUID        NOT NULL REFERENCES payments (id),
    from_status         VARCHAR(24),
    to_status           VARCHAR(24) NOT NULL,
    reason              VARCHAR(255),
    actor               VARCHAR(64) NOT NULL,
    transitioned_at_utc TIMESTAMPTZ NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC')
);

CREATE INDEX idx_payment_history_pid ON payment_status_history (payment_id, transitioned_at_utc ASC);

CREATE TABLE payment_refunds (
    id                  UUID           PRIMARY KEY,
    payment_id          UUID           NOT NULL REFERENCES payments (id),
    amount              NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency            CHAR(3)        NOT NULL,
    status              VARCHAR(24)    NOT NULL CHECK (status IN ('REFUND_PENDING', 'REFUNDED', 'FAILED')),
    reason              VARCHAR(255)   NOT NULL,
    provider_refund_ref VARCHAR(128),
    idempotency_key     VARCHAR(128)   NOT NULL,
    version             BIGINT         NOT NULL DEFAULT 0,
    created_at_utc      TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    updated_at_utc      TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    CONSTRAINT uq_refunds_idempotency UNIQUE (payment_id, idempotency_key)
);

CREATE TABLE idempotency_records (
    id               UUID         PRIMARY KEY,
    idempotency_key  VARCHAR(128) NOT NULL,
    user_id          UUID         NOT NULL,
    endpoint         VARCHAR(128) NOT NULL,
    request_hash     VARCHAR(64)  NOT NULL,
    http_status      INT          NOT NULL,
    response_payload JSONB        NOT NULL,
    expires_at_utc   TIMESTAMPTZ  NOT NULL,
    created_at_utc   TIMESTAMPTZ  NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    CONSTRAINT uq_idempotency_scope UNIQUE (user_id, endpoint, idempotency_key)
);

CREATE INDEX idx_idempotency_expires ON idempotency_records (expires_at_utc);

CREATE TABLE outbox_events (
    id               UUID         PRIMARY KEY,
    aggregate_type   VARCHAR(64)  NOT NULL,
    aggregate_id     VARCHAR(64)  NOT NULL,
    topic            VARCHAR(128) NOT NULL,
    event_type       VARCHAR(64)  NOT NULL,
    event_version    VARCHAR(16)  NOT NULL,
    payload          JSONB        NOT NULL,
    correlation_id   VARCHAR(64),
    created_at_utc   TIMESTAMPTZ  NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    published_at_utc TIMESTAMPTZ
);

CREATE INDEX idx_payment_outbox_unpublished
    ON outbox_events (created_at_utc)
    WHERE published_at_utc IS NULL;

CREATE TABLE processed_events (
    event_id         UUID        NOT NULL,
    consumer_group   VARCHAR(64) NOT NULL,
    processed_at_utc TIMESTAMPTZ NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    PRIMARY KEY (event_id, consumer_group)
);
