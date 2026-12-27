CREATE TABLE disputes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id UUID NOT NULL UNIQUE REFERENCES deals (id),
    opened_by UUID NOT NULL REFERENCES users (id),
    reason TEXT NOT NULL CHECK (btrim(reason) <> ''),
    status VARCHAR(16) NOT NULL CHECK (status IN ('OPEN', 'RESOLVED')),
    opened_at TIMESTAMPTZ NOT NULL,
    sla_due_at TIMESTAMPTZ NOT NULL,
    resolution VARCHAR(24) CHECK (resolution IN ('RELEASE_TO_EXECUTOR', 'REFUND_TO_CUSTOMER')),
    resolution_comment TEXT,
    resolved_by UUID REFERENCES users (id),
    resolved_at TIMESTAMPTZ,
    CHECK (status <> 'RESOLVED' OR (resolution IS NOT NULL AND resolved_by IS NOT NULL
           AND resolved_at IS NOT NULL AND resolution_comment IS NOT NULL AND btrim(resolution_comment) <> ''))
);
CREATE INDEX ix_disputes_queue ON disputes (status, sla_due_at);

ALTER TABLE files DROP CONSTRAINT files_purpose_check;
ALTER TABLE files ADD CHECK (purpose IN ('AVATAR', 'PASSPORT', 'INN_DOC', 'PORTFOLIO',
                                       'DELIVERABLE', 'CHAT_ATTACHMENT', 'DISPUTE'));
ALTER TABLE files ADD COLUMN dispute_id UUID REFERENCES disputes (id);
CREATE INDEX ix_files_dispute ON files (dispute_id) WHERE dispute_id IS NOT NULL;
