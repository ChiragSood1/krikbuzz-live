CREATE TABLE krikbuzz.achievements (
 match_id text NOT NULL REFERENCES krikbuzz.match_streams(id) ON DELETE CASCADE,
 user_id uuid NOT NULL REFERENCES krikbuzz.users(id) ON DELETE CASCADE,
 code text NOT NULL,
 unlocked_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 PRIMARY KEY(match_id,user_id,code)
);
