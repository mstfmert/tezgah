-- Offers are chat messages of kind 'OFFER' carrying an amount; the seller's answer is a system
-- message that points back at the offer. Status is derived from the history, never stored.
ALTER TABLE messages
    ADD COLUMN amount_kurus bigint,
    ADD COLUMN reply_to     uuid REFERENCES messages (id) ON DELETE CASCADE;

-- At most one answer per offer, even under concurrent requests.
CREATE UNIQUE INDEX messages_one_answer_per_offer ON messages (reply_to) WHERE reply_to IS NOT NULL;

-- A user's saved searches. seen_at moves forward when they open the results, so the app can show
-- how many listings arrived since.
CREATE TABLE saved_searches (
    id          uuid PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    query       jsonb       NOT NULL,
    query_key   text        NOT NULL,
    created_at  timestamptz NOT NULL,
    seen_at     timestamptz NOT NULL,
    UNIQUE (user_id, query_key)
);

CREATE INDEX saved_searches_user ON saved_searches (user_id, created_at DESC);
