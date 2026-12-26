-- Schema from docs/sovereigngate-prisma-schema.md and docs/sovereigngate-transaction-ledger.md.
-- Every business record belongs to a merchant.

CREATE TABLE merchants (
    id                uuid PRIMARY KEY,
    name              varchar(200) NOT NULL,
    slug              varchar(100) NOT NULL UNIQUE,
    status            varchar(20)  NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'SUSPENDED', 'ARCHIVED')),
    authhub_tenant_id varchar(255) NOT NULL UNIQUE,
    authhub_client_id varchar(255) NOT NULL UNIQUE,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    updated_at        timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE merchant_users (
    id              uuid PRIMARY KEY,
    merchant_id     uuid         NOT NULL REFERENCES merchants (id),
    authhub_user_id varchar(255) NOT NULL,
    role            varchar(20)  NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'FINANCE', 'DEVELOPER', 'VIEWER')),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    UNIQUE (merchant_id, authhub_user_id)
);
CREATE INDEX merchant_users_user_idx ON merchant_users (authhub_user_id);

CREATE TABLE api_keys (
    id           uuid PRIMARY KEY,
    merchant_id  uuid         NOT NULL REFERENCES merchants (id),
    name         varchar(100) NOT NULL,
    hashed_key   varchar(255) NOT NULL UNIQUE,
    last_used_at timestamptz,
    expires_at   timestamptz,
    revoked_at   timestamptz,
    created_at   timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX api_keys_merchant_idx ON api_keys (merchant_id);

CREATE TABLE provider_connections (
    id                    uuid PRIMARY KEY,
    merchant_id           uuid        NOT NULL REFERENCES merchants (id),
    provider              varchar(20) NOT NULL CHECK (provider IN ('MTN', 'AIRTEL', 'FLUTTERWAVE', 'SANDBOX')),
    credentials_encrypted jsonb,
    status                varchar(20) NOT NULL CHECK (status IN ('PENDING', 'CONNECTED', 'FAILED', 'DISCONNECTED')),
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    -- Lets other tables prove that a connection belongs to the same merchant
    UNIQUE (id, merchant_id),
    CHECK (provider = 'SANDBOX' OR credentials_encrypted IS NOT NULL)
);
-- One live connection per provider, so it is always clear which account collects the money
CREATE UNIQUE INDEX provider_connections_live_idx ON provider_connections (merchant_id, provider)
    WHERE status = 'CONNECTED';

CREATE TABLE payments (
    id                     uuid PRIMARY KEY,
    merchant_id            uuid           NOT NULL REFERENCES merchants (id),
    provider_connection_id uuid           NOT NULL,
    provider               varchar(20)    NOT NULL,
    amount                 numeric(18, 2) NOT NULL CHECK (amount > 0),
    currency               varchar(3)     NOT NULL,
    reference              varchar(100)   NOT NULL,
    provider_reference     varchar(255),
    status                 varchar(20)    NOT NULL
        CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'CANCELLED', 'REFUNDED')),
    metadata               jsonb,
    created_at             timestamptz    NOT NULL DEFAULT now(),
    updated_at             timestamptz    NOT NULL DEFAULT now(),
    UNIQUE (id, merchant_id),
    FOREIGN KEY (provider_connection_id, merchant_id) REFERENCES provider_connections (id, merchant_id)
);
-- Supports keyset paging: WHERE merchant_id = ? AND (created_at, id) < (?, ?)
CREATE INDEX payments_history_idx ON payments (merchant_id, created_at DESC, id DESC);
CREATE INDEX payments_reference_idx ON payments (merchant_id, reference);

CREATE TABLE payment_events (
    id         uuid PRIMARY KEY,
    payment_id uuid        NOT NULL REFERENCES payments (id),
    type       varchar(50) NOT NULL,
    payload    jsonb,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX payment_events_payment_idx ON payment_events (payment_id, created_at);

CREATE TABLE refunds (
    id                 uuid PRIMARY KEY,
    merchant_id        uuid           NOT NULL,
    payment_id         uuid           NOT NULL,
    amount             numeric(18, 2) NOT NULL CHECK (amount > 0),
    reason             varchar(500),
    status             varchar(20)    NOT NULL CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED')),
    provider_reference varchar(255),
    created_at         timestamptz    NOT NULL DEFAULT now(),
    updated_at         timestamptz    NOT NULL DEFAULT now(),
    FOREIGN KEY (payment_id, merchant_id) REFERENCES payments (id, merchant_id)
);
CREATE INDEX refunds_payment_idx ON refunds (payment_id);

-- Payments add a positive amount and refunds a negative one; the sum is the merchant's net position
CREATE TABLE ledger_entries (
    id          uuid PRIMARY KEY,
    merchant_id uuid           NOT NULL REFERENCES merchants (id),
    payment_id  uuid           REFERENCES payments (id),
    refund_id   uuid           REFERENCES refunds (id),
    type        varchar(20)    NOT NULL CHECK (type IN ('PAYMENT', 'REFUND', 'ADJUSTMENT', 'REVERSAL', 'CHARGEBACK')),
    amount      numeric(18, 2) NOT NULL CHECK (amount <> 0),
    currency    varchar(3)     NOT NULL,
    description varchar(500),
    metadata    jsonb,
    created_at  timestamptz    NOT NULL DEFAULT now()
);
CREATE INDEX ledger_entries_merchant_idx ON ledger_entries (merchant_id, created_at DESC, id DESC);
CREATE INDEX ledger_entries_payment_idx ON ledger_entries (payment_id);
-- The last line of defence against counting the same money twice
CREATE UNIQUE INDEX ledger_entries_one_per_payment_idx ON ledger_entries (payment_id) WHERE type = 'PAYMENT';
CREATE UNIQUE INDEX ledger_entries_one_per_refund_idx ON ledger_entries (refund_id) WHERE type = 'REFUND';

CREATE TABLE checkout_sessions (
    id          uuid PRIMARY KEY,
    merchant_id uuid           NOT NULL REFERENCES merchants (id),
    payment_id  uuid           REFERENCES payments (id),
    amount      numeric(18, 2) NOT NULL CHECK (amount > 0),
    currency    varchar(3)     NOT NULL,
    reference   varchar(100)   NOT NULL,
    status      varchar(20)    NOT NULL,
    expires_at  timestamptz    NOT NULL,
    created_at  timestamptz    NOT NULL DEFAULT now()
);
CREATE INDEX checkout_sessions_merchant_idx ON checkout_sessions (merchant_id, created_at DESC);

CREATE TABLE webhook_endpoints (
    id               uuid PRIMARY KEY,
    merchant_id      uuid        NOT NULL REFERENCES merchants (id),
    url              text        NOT NULL,
    secret_encrypted text        NOT NULL,
    active           boolean     NOT NULL DEFAULT true,
    created_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX webhook_endpoints_merchant_idx ON webhook_endpoints (merchant_id) WHERE active;

-- Events waiting for webhook delivery. processed_at stays empty until the delivery job has handled the row.
CREATE TABLE events (
    id           uuid PRIMARY KEY,
    merchant_id  uuid        NOT NULL REFERENCES merchants (id),
    aggregate_id uuid        NOT NULL,
    type         varchar(50) NOT NULL,
    payload      jsonb       NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    processed_at timestamptz
);
CREATE INDEX events_waiting_idx ON events (created_at) WHERE processed_at IS NULL;

CREATE TABLE webhook_deliveries (
    id              uuid PRIMARY KEY,
    endpoint_id     uuid        NOT NULL REFERENCES webhook_endpoints (id),
    event_id        uuid        NOT NULL REFERENCES events (id),
    attempts        integer     NOT NULL DEFAULT 0,
    status          varchar(20) NOT NULL CHECK (status IN ('PENDING', 'DELIVERED', 'DEAD')),
    response_code   integer,
    next_attempt_at timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (endpoint_id, event_id)
);
CREATE INDEX webhook_deliveries_due_idx ON webhook_deliveries (next_attempt_at) WHERE status = 'PENDING';

CREATE TABLE audit_logs (
    id          uuid PRIMARY KEY,
    merchant_id uuid         NOT NULL REFERENCES merchants (id),
    actor_id    varchar(255),
    action      varchar(100) NOT NULL,
    resource    varchar(255) NOT NULL,
    metadata    jsonb,
    created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX audit_logs_merchant_idx ON audit_logs (merchant_id, created_at DESC);

CREATE TABLE idempotency_keys (
    merchant_id  uuid         NOT NULL REFERENCES merchants (id),
    key          varchar(100) NOT NULL,
    request_hash varchar(64)  NOT NULL,
    resource_id  uuid         NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (merchant_id, key)
);

-- Financial history and audit records can be added to, never changed
CREATE FUNCTION refuse_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME;
END;
$$;
CREATE TRIGGER ledger_entries_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON ledger_entries
    FOR EACH STATEMENT EXECUTE FUNCTION refuse_change();
CREATE TRIGGER payment_events_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON payment_events
    FOR EACH STATEMENT EXECUTE FUNCTION refuse_change();
CREATE TRIGGER audit_logs_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_logs
    FOR EACH STATEMENT EXECUTE FUNCTION refuse_change();
