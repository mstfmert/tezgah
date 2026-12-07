-- A mobile number confirmed by SMS. Like the email, it is stored encrypted and found by a keyed
-- hash, so a database dump reveals no numbers. One number belongs to at most one live account.
ALTER TABLE users ADD COLUMN phone_hash bytea;
ALTER TABLE users ADD COLUMN phone_enc bytea;
ALTER TABLE users ADD COLUMN phone_verified_at timestamptz;
CREATE UNIQUE INDEX users_phone_hash ON users (phone_hash) WHERE phone_hash IS NOT NULL;

-- One-time SMS codes. Only a keyed hash of each code is kept; a code works once, for a few
-- minutes, and is locked after a handful of wrong guesses.
CREATE TABLE phone_codes (
    id          uuid PRIMARY KEY,
    purpose     text        NOT NULL,              -- 'verify' (add to account) or 'login'
    phone_hash  bytea       NOT NULL,
    user_id     uuid        REFERENCES users (id) ON DELETE CASCADE,
    code_hash   bytea       NOT NULL,
    attempts    int         NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL,
    expires_at  timestamptz NOT NULL,
    used_at     timestamptz
);
CREATE INDEX phone_codes_by_phone ON phone_codes (phone_hash, created_at DESC);
