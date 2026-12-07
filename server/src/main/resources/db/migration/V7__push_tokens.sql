-- Firebase Cloud Messaging tokens, one per app installation. Tied to the session that registered
-- it, so signing out of a device (or ending all sessions) stops its notifications at once.
CREATE TABLE push_tokens (
    token      text PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    session_id uuid        NOT NULL REFERENCES sessions (id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

CREATE INDEX push_tokens_user ON push_tokens (user_id);
