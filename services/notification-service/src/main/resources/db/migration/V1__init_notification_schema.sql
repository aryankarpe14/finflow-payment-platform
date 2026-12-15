CREATE TABLE notifications (
    id                UUID         PRIMARY KEY,
    recipient_user_id UUID         NOT NULL,
    payment_id        UUID,
    channel           VARCHAR(24)  NOT NULL CHECK (channel IN ('EMAIL', 'WEBHOOK', 'IN_APP')),
    event_type        VARCHAR(64)  NOT NULL,
    subject           VARCHAR(255) NOT NULL,
    body              TEXT         NOT NULL,
    status            VARCHAR(24)  NOT NULL CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempt_count     INT          NOT NULL DEFAULT 0,
    created_at_utc    TIMESTAMPTZ  NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    sent_at_utc       TIMESTAMPTZ
);

CREATE INDEX idx_notifications_recipient ON notifications (recipient_user_id, created_at_utc DESC);

CREATE TABLE processed_events (
    event_id         UUID        NOT NULL,
    consumer_group   VARCHAR(64) NOT NULL,
    processed_at_utc TIMESTAMPTZ NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    PRIMARY KEY (event_id, consumer_group)
);
