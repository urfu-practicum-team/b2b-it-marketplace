-- Сделка создаётся при выборе отклика. Ставка комиссии фиксируется в момент создания сделки.
CREATE TABLE deals (
    id                UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id          UUID          NOT NULL REFERENCES orders (id),
    proposal_id       UUID          NOT NULL UNIQUE REFERENCES proposals (id),
    customer_id       UUID          NOT NULL REFERENCES customer_profiles (user_id),
    executor_id       UUID          NOT NULL REFERENCES executor_profiles (user_id),
    amount            NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    currency          CHAR(3)       NOT NULL DEFAULT 'RUB' CHECK (currency = 'RUB'),
    commission_rate   NUMERIC(4,2)  NOT NULL CHECK (commission_rate BETWEEN 10 AND 15),
    commission_amount NUMERIC(14,2) GENERATED ALWAYS AS (round(amount * commission_rate / 100, 2)) STORED,
    executor_payout   NUMERIC(14,2) GENERATED ALWAYS AS (amount - round(amount * commission_rate / 100, 2)) STORED,
    status            VARCHAR(16)   NOT NULL DEFAULT 'PENDING_FUNDING'
                      CHECK (status IN ('PENDING_FUNDING', 'IN_PROGRESS', 'IN_REVIEW',
                                        'ACCEPTED', 'COMPLETED', 'DISPUTED',
                                        'CANCELLED', 'REFUNDED')),
    deadline_at       DATE,
    funded_at         TIMESTAMPTZ,
    accepted_at       TIMESTAMPTZ,
    completed_at      TIMESTAMPTZ,
    cancelled_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CHECK (customer_id <> executor_id)
);
-- на заказ — не более одной «живой» сделки (отменённую можно пересоздать с другим исполнителем)
CREATE UNIQUE INDEX ux_deals_order_active ON deals (order_id) WHERE status NOT IN ('CANCELLED', 'REFUNDED');
CREATE INDEX ix_deals_customer ON deals (customer_id, status);
CREATE INDEX ix_deals_executor ON deals (executor_id, status);
COMMENT ON TABLE deals IS 'Сделка: заказ + исполнитель + сумма + зафиксированная комиссия';
