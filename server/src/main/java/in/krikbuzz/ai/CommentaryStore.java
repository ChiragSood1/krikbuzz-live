package in.krikbuzz.ai;

import java.util.List;
import in.krikbuzz.match.Delivery;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class CommentaryStore {
    public record Line(String matchId, long seq, String status, String line) {}
    record Job(Delivery ball, int attempt) {}
    private final JdbcClient db;
    private final JsonMapper json;
    private final ApplicationEventPublisher events;

    CommentaryStore(JdbcClient db, JsonMapper json, ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.events = events;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void queue(Delivery ball) {
        db.sql("INSERT INTO krikbuzz.commentary(match_id,seq) VALUES (?,?)")
                .params(ball.matchId(), ball.seq()).update();
    }

    boolean withinBudget(int limit) {
        return db.sql("SELECT requests FROM krikbuzz.commentary_budget WHERE day=(now() AT TIME ZONE 'UTC')::date")
                .query(Integer.class).optional().orElse(0) < limit;
    }

    @Transactional
    public List<Job> claim(String match, int limit) {
        db.sql("""
                UPDATE krikbuzz.commentary SET status='FAILED'
                WHERE match_id=? AND status='RUNNING' AND attempts>=3 AND due<=statement_timestamp()
                """).param(match).update();
        var jobs = db.sql("""
                SELECT d.payload, c.attempts FROM krikbuzz.commentary c
                JOIN krikbuzz.deliveries d USING(match_id,seq)
                WHERE c.match_id=? AND status IN ('PENDING','RUNNING') AND due<=statement_timestamp()
                ORDER BY c.seq DESC LIMIT 6 FOR UPDATE OF c SKIP LOCKED
                """).param(match).query((r,i) -> new Job(json.readValue(r.getString(1), Delivery.class),
                        r.getInt(2)+1)).list();
        if (jobs.isEmpty()) return jobs;
        if (limit <= 0 || limit != Integer.MAX_VALUE && db.sql("""
                INSERT INTO krikbuzz.commentary_budget AS b(day,requests)
                VALUES ((now() AT TIME ZONE 'UTC')::date,1)
                ON CONFLICT(day) DO UPDATE SET requests=b.requests+1 WHERE b.requests<?
                """).param(limit).update() == 0) return List.of();
        for (Job job : jobs) {
            db.sql("""
                    UPDATE krikbuzz.commentary SET attempts=?,status='RUNNING',due=now()+interval '20 seconds'
                    WHERE match_id=? AND seq=?
                    """).params(job.attempt(),match,job.ball().seq()).update();
        }
        return jobs;
    }

    @Transactional
    public void finish(Job job, String line) {
        var ball = job.ball();
        String status = line != null ? "READY" : job.attempt() >= 3 ? "FAILED" : "PENDING";
        int changed = db.sql("""
                UPDATE krikbuzz.commentary SET status=?,line=?,due=now()+? * interval '1 second'
                WHERE match_id=? AND seq=? AND attempts=? AND status='RUNNING'
                """).params(status,line,job.attempt()==1 ? 5 : 30,ball.matchId(),ball.seq(),job.attempt()).update();
        if (changed == 1) events.publishEvent(new Line(ball.matchId(),ball.seq(),status,line));
    }

    public List<Line> read(String match, Long since) {
        return db.sql("""
                SELECT match_id,seq,status,line FROM krikbuzz.commentary WHERE match_id=?
                """ + (since == null ? " ORDER BY seq DESC LIMIT 100" : " AND seq>? ORDER BY seq LIMIT 100"))
                .params(since == null ? new Object[]{match} : new Object[]{match,since})
                .query(Line.class).list();
    }
}
