CREATE TABLE ledger_accounts (
    id              UUID           PRIMARY KEY,
    owner_user_id   UUID,
    account_code    VARCHAR(64)    NOT NULL UNIQUE,
    account_type    VARCHAR(24)    NOT NULL CHECK (account_type IN ('ASSET', 'LIABILITY', 'REVENUE', 'CLEARING')),
    currency        CHAR(3)        NOT NULL,
    posted_balance  NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    held_balance    NUMERIC(19, 4) NOT NULL DEFAULT 0.0000 CHECK (held_balance >= 0),
    status          VARCHAR(24)    NOT NULL CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    version         BIGINT         NOT NULL DEFAULT 0,
    created_at_utc  TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    updated_at_utc  TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    CONSTRAINT chk_liability_available CHECK (account_type <> 'LIABILITY' OR posted_balance >= held_balance)
);

CREATE UNIQUE INDEX uq_owner_type_currency
    ON ledger_accounts (owner_user_id, account_type, currency)
    WHERE owner_user_id IS NOT NULL;

CREATE TABLE ledger_transactions (
    id               UUID           PRIMARY KEY,
    payment_id       UUID,
    transaction_type VARCHAR(32)    NOT NULL CHECK (transaction_type IN ('DEPOSIT', 'PAYMENT_SETTLEMENT', 'FEE_CAPTURE', 'REFUND', 'REVERSAL')),
    idempotency_key  VARCHAR(128)   NOT NULL UNIQUE,
    description      VARCHAR(255)   NOT NULL,
    currency         CHAR(3)        NOT NULL,
    total_amount     NUMERIC(19, 4) NOT NULL CHECK (total_amount > 0),
    reverses_tx_id   UUID           REFERENCES ledger_transactions (id),
    posted_at_utc    TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC')
);

CREATE INDEX idx_ledger_tx_payment ON ledger_transactions (payment_id);

CREATE TABLE journal_entries (
    id             UUID           PRIMARY KEY,
    transaction_id UUID           NOT NULL REFERENCES ledger_transactions (id),
    account_id     UUID           NOT NULL REFERENCES ledger_accounts (id),
    entry_type     VARCHAR(12)    NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    amount         NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency       CHAR(3)        NOT NULL,
    balance_after  NUMERIC(19, 4) NOT NULL,
    created_at_utc TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC')
);

CREATE INDEX idx_journal_account_time ON journal_entries (account_id, created_at_utc DESC);
CREATE INDEX idx_journal_tx ON journal_entries (transaction_id);

CREATE TABLE ledger_holds (
    id             UUID           PRIMARY KEY,
    payment_id     UUID           NOT NULL UNIQUE,
    account_id     UUID           NOT NULL REFERENCES ledger_accounts (id),
    amount         NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency       CHAR(3)        NOT NULL,
    status         VARCHAR(24)    NOT NULL CHECK (status IN ('ACTIVE', 'CAPTURED', 'RELEASED', 'EXPIRED')),
    expires_at_utc TIMESTAMPTZ    NOT NULL,
    created_at_utc TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    updated_at_utc TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC')
);

CREATE TABLE reconciliation_reports (
    id                UUID           PRIMARY KEY,
    report_date       DATE           NOT NULL,
    currency          CHAR(3)        NOT NULL,
    total_debits      NUMERIC(19, 4) NOT NULL,
    total_credits     NUMERIC(19, 4) NOT NULL,
    balanced          BOOLEAN        NOT NULL,
    discrepancy_count INT            NOT NULL,
    generated_at_utc  TIMESTAMPTZ    NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    CONSTRAINT uq_recon_date_currency UNIQUE (report_date, currency)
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

CREATE INDEX idx_ledger_outbox_unpublished
    ON outbox_events (created_at_utc)
    WHERE published_at_utc IS NULL;

CREATE TABLE processed_events (
    event_id         UUID        NOT NULL,
    consumer_group   VARCHAR(64) NOT NULL,
    processed_at_utc TIMESTAMPTZ NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
    PRIMARY KEY (event_id, consumer_group)
);
