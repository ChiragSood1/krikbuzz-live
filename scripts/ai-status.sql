SELECT * FROM krikbuzz.interactive_budget ORDER BY day DESC LIMIT 2;
SELECT * FROM krikbuzz.commentary_budget ORDER BY day DESC LIMIT 1;
SELECT * FROM krikbuzz.digest_budget ORDER BY day DESC LIMIT 1;
SELECT status,count(*),min(seq) oldest FROM krikbuzz.commentary GROUP BY status;
SELECT attempts,count(*) FROM krikbuzz.digests WHERE highlights IS NULL GROUP BY attempts;
