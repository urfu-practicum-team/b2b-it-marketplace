CREATE TABLE nda_agreements (                  -- NDA по сделке: текст и решение исполнителя
    id                 UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id            UUID        NOT NULL UNIQUE REFERENCES deals (id) ON DELETE CASCADE,
    template_version   VARCHAR(16) NOT NULL DEFAULT 'v1',
    rendered_body      TEXT        NOT NULL,
    status             VARCHAR(16) NOT NULL DEFAULT 'SENT' CHECK (status IN ('SENT', 'ACCEPTED', 'REJECTED')),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at         TIMESTAMPTZ,
    CHECK ((status = 'SENT') = (decided_at IS NULL)),
    CHECK (decided_at IS NULL OR decided_at >= created_at)
);
