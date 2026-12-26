CREATE TABLE krikbuzz.support (
 match_id text NOT NULL REFERENCES krikbuzz.match_streams(id) ON DELETE CASCADE,
 game_id bigint NOT NULL CHECK (game_id>0),
 user_id uuid NOT NULL REFERENCES krikbuzz.users(id) ON DELETE CASCADE,
 team text NOT NULL,
 PRIMARY KEY(match_id,game_id,user_id)
);
