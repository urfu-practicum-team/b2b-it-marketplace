-- Сдача результата по сделке (может быть несколько итераций) и привязка файлов результата.
CREATE TABLE deal_submissions (
    id               UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id          UUID        NOT NULL REFERENCES deals (id) ON DELETE CASCADE,
    comment          TEXT,
    status           VARCHAR(24) NOT NULL DEFAULT 'SUBMITTED'
                     CHECK (status IN ('SUBMITTED', 'ACCEPTED', 'REVISION_REQUESTED')),
    revision_comment TEXT,
    submitted_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_at      TIMESTAMPTZ
);
CREATE INDEX ix_submissions_deal ON deal_submissions (deal_id, submitted_at DESC);

ALTER TABLE files
    ADD COLUMN submission_id UUID REFERENCES deal_submissions (id) ON DELETE CASCADE,
    ADD CONSTRAINT ck_files_single_owner_entity CHECK (portfolio_item_id IS NULL OR submission_id IS NULL);
CREATE INDEX ix_files_submission ON files (submission_id) WHERE submission_id IS NOT NULL;
COMMENT ON TABLE deal_submissions IS 'Сдача результата по сделке (итерации приёмки)';
