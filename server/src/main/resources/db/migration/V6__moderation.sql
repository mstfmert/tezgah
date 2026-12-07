-- Moderation: who may moderate, suspended accounts, how reports were closed, the public
-- notice-and-takedown form (Law 5651) and an audit trail of every moderator action.

ALTER TABLE users
    ADD COLUMN role              text NOT NULL DEFAULT 'user' CHECK (role IN ('user', 'moderator')),
    ADD COLUMN suspended_at      timestamptz,
    ADD COLUMN suspension_reason text;

ALTER TABLE reports
    ADD COLUMN resolution  text,
    ADD COLUMN resolved_by uuid REFERENCES users (id) ON DELETE SET NULL;

CREATE INDEX reports_open ON reports (target_type, target_id) WHERE resolved_at IS NULL;

-- Filled in by people without an account, so the name and contact are encrypted like other personal data.
CREATE TABLE takedown_requests (
    id          uuid PRIMARY KEY,
    name_enc    bytea       NOT NULL,
    contact_enc bytea       NOT NULL,
    content_ref text        NOT NULL,
    listing_id  uuid,
    reason      text        NOT NULL,
    details     text        NOT NULL,
    created_at  timestamptz NOT NULL,
    resolved_at timestamptz,
    resolution  text,
    resolved_by uuid REFERENCES users (id) ON DELETE SET NULL,
    note        text        NOT NULL DEFAULT ''
);

CREATE INDEX takedown_requests_open ON takedown_requests (created_at) WHERE resolved_at IS NULL;

CREATE TABLE moderation_log (
    id           uuid PRIMARY KEY,
    moderator_id uuid REFERENCES users (id) ON DELETE SET NULL,
    action       text        NOT NULL,
    target_type  text        NOT NULL,
    target_id    uuid        NOT NULL,
    note         text        NOT NULL DEFAULT '',
    created_at   timestamptz NOT NULL
);

CREATE INDEX moderation_log_recent ON moderation_log (created_at DESC);
