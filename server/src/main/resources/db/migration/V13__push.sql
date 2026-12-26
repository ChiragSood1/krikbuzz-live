CREATE TABLE krikbuzz.push_subscriptions (
 endpoint text PRIMARY KEY,
 user_id uuid NOT NULL REFERENCES krikbuzz.users(id) ON DELETE CASCADE,
 p256dh text NOT NULL, auth text NOT NULL,
 last_seq bigint NOT NULL DEFAULT 0
);
