ALTER TABLE deals
    ADD COLUMN payout_account      VARCHAR(20),
    ADD COLUMN cancel_requested_by UUID REFERENCES users (id),
    ADD COLUMN cancel_requested_at TIMESTAMPTZ,
    ADD COLUMN cancel_agreed_at    TIMESTAMPTZ,
    ADD CONSTRAINT ck_deals_payout_account CHECK (payout_account IS NULL OR payout_account ~ '^[0-9]{11,20}$'),
    ADD CONSTRAINT ck_deals_cancel_request CHECK ((cancel_requested_by IS NULL) = (cancel_requested_at IS NULL)),
    ADD CONSTRAINT ck_deals_cancel_agreed CHECK (cancel_agreed_at IS NULL OR cancel_requested_by IS NOT NULL);
COMMENT ON COLUMN deals.payout_account IS 'Кошелёк ЮMoney исполнителя для выплаты по сделке';
COMMENT ON COLUMN deals.cancel_agreed_at IS 'Обе стороны подтвердили отмену оплаченной сделки, выполняется возврат';

CREATE TABLE payments (
    id                  UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id             UUID          NOT NULL REFERENCES deals (id),
    type                VARCHAR(16)   NOT NULL CHECK (type IN ('DEPOSIT', 'PAYOUT', 'REFUND')),
    provider            VARCHAR(16)   NOT NULL CHECK (provider IN ('YOOKASSA', 'FAKE')),
    status              VARCHAR(16)   NOT NULL DEFAULT 'PENDING'
                        CHECK (status IN ('PENDING', 'SUCCEEDED', 'CANCELED')),
    amount              NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    currency            CHAR(3)       NOT NULL DEFAULT 'RUB' CHECK (currency = 'RUB'),
    provider_deal_id    VARCHAR(64)   NOT NULL,
    provider_payment_id VARCHAR(64)   NOT NULL,
    idempotency_key     VARCHAR(64)   NOT NULL UNIQUE,
    confirmation_url    TEXT,
    failure_reason      VARCHAR(64),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    completed_at        TIMESTAMPTZ,
    CONSTRAINT ck_payments_completed CHECK ((status = 'PENDING') = (completed_at IS NULL))
);
CREATE UNIQUE INDEX ux_payments_provider_id ON payments (provider, provider_payment_id);
CREATE UNIQUE INDEX ux_payments_deal_type_live ON payments (deal_id, type) WHERE status <> 'CANCELED';
CREATE INDEX ix_payments_deal ON payments (deal_id, created_at);
CREATE INDEX ix_payments_pending ON payments (created_at) WHERE status = 'PENDING';
COMMENT ON TABLE payments IS 'Операции у платёжного провайдера: резерв (DEPOSIT), выплата (PAYOUT), возврат (REFUND)';

CREATE TABLE payment_webhook_events (
    id               BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    provider         VARCHAR(16)  NOT NULL CHECK (provider IN ('YOOKASSA', 'FAKE')),
    event_id         VARCHAR(160) NOT NULL,
    event_type       VARCHAR(64)  NOT NULL,
    payload          JSONB        NOT NULL,
    received_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    processed_at     TIMESTAMPTZ,
    processing_error TEXT,
    CONSTRAINT ux_payment_webhook_events UNIQUE (provider, event_id)
);
COMMENT ON TABLE payment_webhook_events IS 'Журнал входящих уведомлений провайдера; тело не принимается на веру, статус перезапрашивается';
