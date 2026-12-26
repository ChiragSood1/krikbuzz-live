-- Compare and claim a scheduled tick with the same transaction as its delivery.
ALTER TABLE krikbuzz.match_streams ADD COLUMN tick_due timestamptz;

-- Compact invalidation counters for web replicas. No reordering of the delivery cursor.
CREATE TABLE krikbuzz.feed_versions (
    match_id text PRIMARY KEY REFERENCES krikbuzz.match_streams(id) ON DELETE CASCADE,
    commentary bigint NOT NULL DEFAULT 0,
    reactions bigint NOT NULL DEFAULT 0
);

CREATE FUNCTION krikbuzz.signal_feed_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO krikbuzz.feed_versions AS v (match_id,commentary,reactions)
    VALUES (NEW.match_id, (TG_TABLE_NAME='commentary')::int, (TG_TABLE_NAME='reactions')::int)
    ON CONFLICT (match_id) DO UPDATE
       SET commentary=v.commentary+excluded.commentary, reactions=v.reactions+excluded.reactions;
    RETURN NEW;
END;
$$;

CREATE TRIGGER signal_commentary AFTER UPDATE OF status ON krikbuzz.commentary
FOR EACH ROW WHEN (NEW.status IN ('READY','FAILED') AND OLD.status IS DISTINCT FROM NEW.status)
EXECUTE FUNCTION krikbuzz.signal_feed_change();

CREATE TRIGGER signal_reaction AFTER INSERT ON krikbuzz.reactions
FOR EACH ROW EXECUTE FUNCTION krikbuzz.signal_feed_change();
