CREATE FUNCTION platform_commission(amount NUMERIC, rate NUMERIC) RETURNS NUMERIC
    LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
    RETURN round(amount * rate / 100, 2);
COMMENT ON FUNCTION platform_commission(NUMERIC, NUMERIC) IS 'Комиссия платформы: сумма × ставка / 100, округление до копеек половина вверх';

ALTER TABLE deals
    DROP COLUMN executor_payout,
    DROP COLUMN commission_amount;
ALTER TABLE deals
    ADD COLUMN commission_amount NUMERIC(14,2) GENERATED ALWAYS AS (platform_commission(amount, commission_rate)) STORED,
    ADD COLUMN executor_payout   NUMERIC(14,2) GENERATED ALWAYS AS (amount - platform_commission(amount, commission_rate)) STORED;

ALTER TABLE deals
    ADD COLUMN description         TEXT,
    ADD COLUMN acceptance_criteria TEXT;
UPDATE deals d
SET description = o.description, acceptance_criteria = o.acceptance_criteria
FROM orders o
WHERE o.id = d.order_id;
ALTER TABLE deals ALTER COLUMN description SET NOT NULL;
COMMENT ON COLUMN deals.description IS 'Описание задания на момент создания сделки';
COMMENT ON COLUMN deals.acceptance_criteria IS 'Условия приёмки на момент создания сделки';

ALTER TABLE deal_submissions
    ADD COLUMN result_url VARCHAR(2048),
    ADD CONSTRAINT ck_submissions_result_url CHECK (result_url IS NULL OR result_url ~ '^https?://[^[:space:]]+$');
COMMENT ON COLUMN deal_submissions.result_url IS 'Ссылка на результат, если он не передан файлом';
