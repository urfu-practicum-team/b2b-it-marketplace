CREATE TABLE reviews (
    id         UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id    UUID          NOT NULL REFERENCES deals (id),
    author_id  UUID          NOT NULL REFERENCES users (id),
    target_id  UUID          NOT NULL REFERENCES users (id),
    rating     SMALLINT      NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment    VARCHAR(2000) NOT NULL CHECK (btrim(comment) <> ''),
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ux_reviews_deal_author UNIQUE (deal_id, author_id),
    CHECK (author_id <> target_id)
);
CREATE INDEX ix_reviews_target ON reviews (target_id, created_at DESC);
COMMENT ON TABLE reviews IS 'Отзывы заказчиков об исполнителях по завершённым сделкам';
