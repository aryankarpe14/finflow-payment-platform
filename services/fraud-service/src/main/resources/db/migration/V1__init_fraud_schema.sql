CREATE TABLE fraud_evaluations (
    id               UUID           PRIMARY KEY,
    payment_id       UUID           NOT NULL UNIQUE,
    user_id          UUID           NOT NULL,
    amount           NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency         CHAR(3)        NOT NULL,
    risk_score       INT            NOT NULL CHECK (risk_score BETWEEN 0 AND 100),
    decision         VARCHAR(16)    NOT NULL CHECK (decision IN ('APPROVE', 'REVIEW', 'REJECT')),
    model_version    VARCHAR(64)    NOT NULL,
    feature_snapshot JSONB          NOT NULL,
    reviewed_by      VARCHAR(128),
    evaluated_at_utc TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    reviewed_at_utc  TIMESTAMPTZ
);

CREATE INDEX idx_fraud_user_time ON fraud_evaluations (user_id, evaluated_at_utc DESC);

CREATE TABLE fraud_rule_hits (
    id            UUID         PRIMARY KEY,
    evaluation_id UUID         NOT NULL REFERENCES fraud_evaluations (id) ON DELETE CASCADE,
    rule_code     VARCHAR(64)  NOT NULL,
    score_delta   INT          NOT NULL,
    explanation   VARCHAR(255) NOT NULL
);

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

CREATE INDEX idx_fraud_outbox_unpublished
    ON outbox_events (created_at_utc)
    WHERE published_at_utc IS NULL;

CREATE TABLE processed_events (
    event_id         UUID        NOT NULL,
    consumer_group   VARCHAR(64) NOT NULL,
    processed_at_utc TIMESTAMPTZ NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    PRIMARY KEY (event_id, consumer_group)
);
