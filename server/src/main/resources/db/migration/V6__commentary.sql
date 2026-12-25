CREATE TABLE krikbuzz.commentary (
    match_id TEXT NOT NULL,
    seq BIGINT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','RUNNING','READY','FAILED')),
    attempts INT NOT NULL DEFAULT 0,
    due TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    line TEXT,
    PRIMARY KEY(match_id,seq),
    FOREIGN KEY(match_id,seq) REFERENCES krikbuzz.deliveries(match_id,seq) ON DELETE CASCADE,
    CHECK ((status='READY') = (line IS NOT NULL))
);
CREATE INDEX commentary_queue ON krikbuzz.commentary(match_id,seq DESC)
    WHERE status IN ('PENDING','RUNNING');

-- Carry earlier deliveries into the same queue. New deliveries get priority.
INSERT INTO krikbuzz.commentary(match_id,seq) SELECT match_id,seq FROM krikbuzz.deliveries;

CREATE TABLE krikbuzz.commentary_budget (
    day DATE PRIMARY KEY,
    requests INT NOT NULL
);
