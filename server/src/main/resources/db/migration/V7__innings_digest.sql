CREATE TABLE krikbuzz.digests (
 match_id text NOT NULL, game_id bigint NOT NULL, innings int NOT NULL, seq bigint NOT NULL,
 attempts int NOT NULL DEFAULT 0, due timestamptz NOT NULL DEFAULT now(), highlights jsonb,
 PRIMARY KEY(match_id,game_id,innings),
 FOREIGN KEY(match_id,seq) REFERENCES krikbuzz.deliveries(match_id,seq) ON DELETE CASCADE,
 CHECK (jsonb_array_length(highlights)=3)
);
CREATE INDEX pending_digest ON krikbuzz.digests(match_id,seq DESC) WHERE highlights IS NULL AND attempts<3;
CREATE TABLE krikbuzz.digest_budget(day date PRIMARY KEY, requests int NOT NULL);
