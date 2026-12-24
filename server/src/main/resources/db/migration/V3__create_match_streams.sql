CREATE TABLE krikbuzz.match_streams (
    id TEXT PRIMARY KEY,
    seq BIGINT NOT NULL DEFAULT 0 CHECK (seq >= 0),
    game_id BIGINT NOT NULL DEFAULT 1 CHECK (game_id > 0)
);

CREATE TABLE krikbuzz.games (
    match_id TEXT NOT NULL REFERENCES krikbuzz.match_streams(id),
    game_id BIGINT NOT NULL,
    first_seq BIGINT NOT NULL CHECK (first_seq > 0),
    last_seq BIGINT NOT NULL CHECK (last_seq >= first_seq),
    card JSONB NOT NULL,
    PRIMARY KEY (match_id, game_id),
    CHECK ((card->>'gameId')::bigint = game_id)
);

-- The primary key serves ordered stream replay. The secondary index locates one over.
CREATE TABLE krikbuzz.deliveries (
    match_id TEXT NOT NULL,
    seq BIGINT NOT NULL CHECK (seq > 0),
    game_id BIGINT NOT NULL,
    innings SMALLINT NOT NULL CHECK (innings IN (1, 2)),
    over_no SMALLINT NOT NULL CHECK (over_no > 0),
    payload JSONB NOT NULL,
    PRIMARY KEY (match_id, seq),
    FOREIGN KEY (match_id, game_id) REFERENCES krikbuzz.games(match_id, game_id),
    CHECK (payload @> jsonb_build_object('matchId', match_id, 'seq', seq, 'gameId', game_id,
                                        'innings', innings, 'over', over_no, 'type', 'ball'))
);

CREATE INDEX deliveries_by_over ON krikbuzz.deliveries (match_id, game_id, innings, over_no, seq);

INSERT INTO krikbuzz.match_streams (id) VALUES ('demo');
