CREATE TABLE auth_sessions (
    id               UUID        PRIMARY KEY,
    user_id          UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    refresh_token_id UUID        NOT NULL,
    expires_at       TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_auth_sessions_user_id ON auth_sessions (user_id);
