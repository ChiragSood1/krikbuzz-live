-- One immutable tally per locked over. The unique prediction row carries the win.
ALTER TABLE krikbuzz.predictions
    ADD COLUMN low_votes integer,
    ADD COLUMN mid_votes integer,
    ADD COLUMN high_votes integer,
    ADD COLUMN crowd_win boolean NOT NULL DEFAULT false;

CREATE VIEW krikbuzz.locked_votes AS
SELECT match_id,game_id,innings,over_no,
       count(*) FILTER (WHERE bucket='0-5')::int AS lo,
       count(*) FILTER (WHERE bucket='6-10')::int AS mid,
       count(*) FILTER (WHERE bucket='11+')::int AS hi
FROM krikbuzz.predictions GROUP BY match_id,game_id,innings,over_no;

CREATE FUNCTION krikbuzz.crowd_favourite(lo integer, mid integer, hi integer)
RETURNS text LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE WHEN lo>greatest(mid,hi) THEN '0-5'
                WHEN mid>greatest(lo,hi) THEN '6-10'
                WHEN hi>greatest(lo,mid) THEN '11+' END
$$;

UPDATE krikbuzz.predictions p SET low_votes=v.lo,mid_votes=v.mid,high_votes=v.hi,
    crowd_win=coalesce(points=10 AND lo+mid+hi>=5 AND bucket<>krikbuzz.crowd_favourite(lo,mid,hi),false)
FROM krikbuzz.locked_votes v
WHERE (p.match_id,p.game_id,p.innings,p.over_no)=(v.match_id,v.game_id,v.innings,v.over_no)
AND p.status='SETTLED';
