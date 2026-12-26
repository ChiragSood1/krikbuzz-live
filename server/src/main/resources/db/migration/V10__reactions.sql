CREATE TABLE krikbuzz.reactions (
 match_id text NOT NULL, seq bigint NOT NULL,
 user_id uuid NOT NULL REFERENCES krikbuzz.users(id) ON DELETE CASCADE,
 kind smallint NOT NULL CHECK (kind BETWEEN 0 AND 5),
 PRIMARY KEY(match_id,seq,user_id),
 FOREIGN KEY(match_id,seq) REFERENCES krikbuzz.deliveries(match_id,seq) ON DELETE CASCADE
);
