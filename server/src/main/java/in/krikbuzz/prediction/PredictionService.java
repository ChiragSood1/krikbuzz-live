package in.krikbuzz.prediction;

import java.util.UUID;

import in.krikbuzz.match.Delivery;
import in.krikbuzz.match.MatchStore;
import in.krikbuzz.match.Scorecard.PredictionTarget;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PredictionService {
    public record Changed(String matchId) {}
    record Accepted(PredictionTarget target, String bucket, String status) {}

    private final MatchStore matches;
    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    PredictionService(MatchStore matches, JdbcClient db, ApplicationEventPublisher events) {
        this.matches = matches;
        this.db = db;
        this.events = events;
    }

    @Transactional
    public Accepted submit(String id, UUID fan, Long expectedGame, int innings, int over, String bucket) {
        if (innings < 1 || innings > 2 || over < 1 || over > 20 || !Scoring.BUCKETS.contains(bucket)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var state = matches.lock(id);
        var target = state.nextPrediction();
        if (target == null || target.innings() != innings || target.over() != over
                || (expectedGame != null && expectedGame != target.gameId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Target closed or changed");
        }
        int inserted = db.sql("""
                INSERT INTO krikbuzz.predictions
                    (match_id, game_id, innings, over_no, user_id, bucket, created_seq)
                VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """).params(id, target.gameId(), innings, over, fan, bucket, state.seq()).update();
        if (inserted == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Already submitted");
        changed(id);
        return new Accepted(target, bucket, "PENDING");
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onDelivery(Delivery ball) {
        boolean finished = ball.inningsComplete() || (ball.legal() && ball.ballInOver() == 6);
        if (finished) settle(ball);
        if (finished || ball.attemptInOver() == 1) changed(ball.matchId());
    }

    // Under the stream lock. Retrying a completed over never rewrites a resolved pick.
    int settle(Delivery ball) {
        int runs = db.sql("""
                SELECT sum((payload->>'runs')::integer) FROM krikbuzz.deliveries
                WHERE match_id = ? AND game_id = ? AND innings = ? AND over_no = ? AND seq <= ?
                """).params(ball.matchId(), ball.gameId(), ball.innings(), ball.over(), ball.seq())
                .query(Integer.class).single();
        int settled = db.sql("""
                UPDATE krikbuzz.predictions SET status = 'SETTLED', actual_runs = ?, resolved_seq = ?,
                    points = CASE bucket WHEN '0-5' THEN ? WHEN '6-10' THEN ? ELSE ? END
                WHERE match_id = ? AND game_id = ? AND innings = ? AND over_no = ? AND status = 'PENDING'
                """).params(runs, ball.seq(), Scoring.points("0-5", runs), Scoring.points("6-10", runs),
                        Scoring.points("11+", runs), ball.matchId(), ball.gameId(), ball.innings(), ball.over()).update();
        // The same stream lock excludes all late votes from the first attempt onwards.
        if (settled > 0) db.sql("""
                UPDATE krikbuzz.predictions p SET low_votes=lo,mid_votes=mid,high_votes=hi,
                    crowd_win=coalesce(points=10 AND lo+mid+hi>=5
                        AND bucket<>krikbuzz.crowd_favourite(lo,mid,hi),false)
                FROM krikbuzz.locked_votes v
                WHERE (p.match_id,p.game_id,p.innings,p.over_no)=(v.match_id,v.game_id,v.innings,v.over_no)
                AND p.match_id=? AND p.game_id=? AND p.innings=? AND p.over_no=? AND p.resolved_seq=?
                """).params(ball.matchId(),ball.gameId(),ball.innings(),ball.over(),ball.seq()).update();
        if (ball.inningsComplete()) {
            db.sql("""
                    UPDATE krikbuzz.predictions SET status = 'VOID', resolved_seq = ?
                    WHERE match_id = ? AND game_id = ? AND innings = ? AND over_no > ? AND status = 'PENDING'
                    """).params(ball.seq(), ball.matchId(), ball.gameId(), ball.innings(), ball.over()).update();
        }
        return settled;
    }

    private void changed(String id) {
        db.sql("UPDATE krikbuzz.match_streams SET board_version = board_version + 1 WHERE id = ?")
                .param(id).update();
        events.publishEvent(new Changed(id));
    }
}
