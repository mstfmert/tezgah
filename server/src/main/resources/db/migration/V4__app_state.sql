-- Small facts about the database itself, such as which recipe built the listings' search vectors.
-- The server compares them with its own at startup and rebuilds what is stale.
CREATE TABLE app_state (
    key   text PRIMARY KEY,
    value text NOT NULL
);
