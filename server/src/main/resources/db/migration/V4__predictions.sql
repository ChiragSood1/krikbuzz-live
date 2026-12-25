ALTER TABLE krikbuzz.match_streams ADD COLUMN board_version BIGINT NOT NULL DEFAULT 0;

-- The next game's opener can be predicted before that game's first delivery creates its card.
CREATE TABLE krikbuzz.predictions (
    match_id TEXT NOT NULL REFERENCES krikbuzz.match_streams(id),
    game_id BIGINT NOT NULL CHECK (game_id > 0),
    innings SMALLINT NOT NULL CHECK (innings IN (1, 2)),
    over_no SMALLINT NOT NULL CHECK (over_no BETWEEN 1 AND 20),
    user_id UUID NOT NULL REFERENCES krikbuzz.users(id),
    bucket TEXT NOT NULL CHECK (bucket IN ('0-5', '6-10', '11+')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    created_seq BIGINT NOT NULL CHECK (created_seq >= 0),
    status TEXT NOT NULL DEFAULT 'PENDING',
    actual_runs INTEGER CHECK (actual_runs >= 0),
    points SMALLINT CHECK (points IN (0, 3, 10)),
    resolved_seq BIGINT,
    PRIMARY KEY (match_id, game_id, innings, over_no, user_id),
    FOREIGN KEY (match_id, resolved_seq) REFERENCES krikbuzz.deliveries(match_id, seq),
    CHECK (resolved_seq > created_seq),
    CHECK ((status = 'PENDING' AND resolved_seq IS NULL AND actual_runs IS NULL AND points IS NULL)
        OR (status = 'VOID' AND resolved_seq IS NOT NULL AND actual_runs IS NULL AND points IS NULL)
        OR (status = 'SETTLED' AND resolved_seq IS NOT NULL AND actual_runs IS NOT NULL AND points IS NOT NULL))
);

CREATE INDEX predictions_history ON krikbuzz.predictions
    (match_id, user_id, game_id DESC, innings DESC, over_no DESC);
