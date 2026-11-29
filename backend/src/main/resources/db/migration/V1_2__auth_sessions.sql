CREATE TABLE auth_sessions (
    id               UUID        PRIMARY KEY,
    user_id          UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    refresh_token_id UUID        NOT NULL,
    expires_at       TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_auth_sessions_user_id ON auth_sessions (user_id);

CREATE FUNCTION revoke_user_auth_sessions() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    DELETE FROM auth_sessions WHERE user_id = NEW.id;
    RETURN NEW;
END;
$$;

CREATE TRIGGER revoke_user_auth_sessions
AFTER UPDATE OF password_hash, status ON users
FOR EACH ROW
WHEN (OLD.password_hash IS DISTINCT FROM NEW.password_hash
    OR (OLD.status IS DISTINCT FROM NEW.status AND NEW.status <> 'ACTIVE'))
EXECUTE FUNCTION revoke_user_auth_sessions();
