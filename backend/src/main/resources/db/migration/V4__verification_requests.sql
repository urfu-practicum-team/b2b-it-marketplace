CREATE TABLE verification_requests (
    id               UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    executor_id      UUID        NOT NULL REFERENCES executor_profiles (user_id) ON DELETE CASCADE,
    status           VARCHAR(16) NOT NULL DEFAULT 'PENDING'
                     CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    inn              VARCHAR(12) NOT NULL CHECK (inn ~ '^[0-9]{12}$'),   -- ИНН физлица (тестовый)
    passport_file_id UUID        NOT NULL REFERENCES files (id),         -- только скан, номер не хранится
    inn_file_id      UUID        REFERENCES files (id),
    auto_checks      JSONB,                                              -- {"innChecksum":true,"portfolioCount":3}
    reject_reason    TEXT,
    reviewer_id      UUID        REFERENCES users (id),
    submitted_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_at      TIMESTAMPTZ,
    CHECK (reviewed_at IS NULL OR reviewed_at >= submitted_at),
    CHECK (status <> 'REJECTED' OR reject_reason IS NOT NULL)
);
CREATE UNIQUE INDEX ux_verification_one_pending
    ON verification_requests (executor_id) WHERE status = 'PENDING';
CREATE INDEX ix_verification_queue ON verification_requests (status, submitted_at);
