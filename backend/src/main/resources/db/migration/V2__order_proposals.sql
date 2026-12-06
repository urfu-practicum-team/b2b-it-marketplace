CREATE TABLE proposals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    executor_id UUID NOT NULL REFERENCES executor_profiles (user_id),
    cover_letter TEXT NOT NULL,
    price NUMERIC(14,2) NOT NULL CHECK (price > 0),
    duration_days SMALLINT NOT NULL CHECK (duration_days > 0),
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'WITHDRAWN')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX ux_proposals_pending ON proposals (order_id, executor_id) WHERE status = 'PENDING';
CREATE INDEX ix_proposals_order ON proposals (order_id, created_at DESC);
