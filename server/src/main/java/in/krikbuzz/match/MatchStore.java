package in.krikbuzz.match;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Function;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class MatchStore {
    private final JdbcClient db;
    private final JsonMapper json;
    private final ApplicationEventPublisher events;

    MatchStore(JdbcClient db, JsonMapper json, ApplicationEventPublisher events) {
        this.events = events;
        this.db = db;
        this.json = json;
    }

    /** One statement gives readers both the card and its exact committed cursor. */
    public MatchSnapshot snapshot(String id) {
        return db.sql("""
                SELECT s.seq, g.card FROM krikbuzz.match_streams s
                LEFT JOIN krikbuzz.games g ON g.match_id = s.id AND g.game_id = s.game_id
                WHERE s.id = ?
                """).param(id).query((row, i) -> {
                    long seq = row.getLong("seq");
                    var game = seq == 0 ? opening(id) : json.readValue(row.getString("card"), Scorecard.class);
                    return MatchSnapshot.of(id, seq, game);
                }).optional().orElseThrow(MatchStore::notFound);
    }

    private static Scorecard opening(String id) {
        return MatchSimulator.DEMO.equals(id) ? WankhedeReplay.start(1) : CricketEngine.demo();
    }

    public record Tail(MatchSnapshot snapshot, Delivery last) {}

    /** The common one-ball update needs just one database trip, including the score.
     * A slow room still pages the missing interval up to this same committed boundary. */
    public java.util.Optional<Tail> tail(String id, long since) {
        return db.sql("""
                SELECT s.seq, g.card, d.payload FROM krikbuzz.match_streams s
                JOIN krikbuzz.games g ON g.match_id=s.id AND g.game_id=s.game_id
                JOIN krikbuzz.deliveries d ON d.match_id=s.id AND d.seq=s.seq
                WHERE s.id=? AND s.seq>?
                """).params(id, since).query((row, i) -> new Tail(
                MatchSnapshot.of(id, row.getLong("seq"), json.readValue(row.getString("card"), Scorecard.class)),
                json.readValue(row.getString("payload"), Delivery.class))).optional();
    }

    public long cursor(String id) {
        return db.sql("SELECT seq FROM krikbuzz.match_streams WHERE id = ?")
                .param(id).query(Long.class).optional().orElseThrow(MatchStore::notFound);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown match");
    }

    /**
     * Lock first, then read the game in a fresh READ COMMITTED statement. A writer
     * waiting on another transaction must score against the card that just committed.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public MatchSnapshot lock(String id) {
        db.sql("SELECT seq FROM krikbuzz.match_streams WHERE id = ? FOR UPDATE")
                .param(id).query(Long.class).optional().orElseThrow(MatchStore::notFound);
        return snapshot(id);
    }

    /** Concurrent workers can race for a tick. PostgreSQL rechecks the predicate after waiting. */
    @Transactional
    public boolean appendIfDue(String id, Function<Scorecard, Outcome> select) {
        int claimed = db.sql("""
                UPDATE krikbuzz.match_streams SET tick_due=clock_timestamp()+interval '2500 milliseconds'
                WHERE id=? AND (tick_due IS NULL OR tick_due<=clock_timestamp())
                """).param(id).update();
        if (claimed == 0) return false;
        // The successful UPDATE already holds the stream lock until commit.
        appendLocked(id, snapshot(id), select);
        return true;
    }

    @Transactional
    public Delivery append(String id, Function<Scorecard, Outcome> select) {
        return appendLocked(id, lock(id), select);
    }

    private Delivery appendLocked(String id, MatchSnapshot previous, Function<Scorecard, Outcome> select) {
        // Let any pre-upgrade simulated game finish before changing the format.
        Scorecard game = MatchSimulator.DEMO.equals(id) && previous.game().result() != null
                ? WankhedeReplay.start(previous.game().gameId() + 1) : CricketEngine.ready(previous.game());
        long seq = Math.incrementExact(previous.seq());
        var play = CricketEngine.play(game, select.apply(game));
        var time = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Delivery ball = Delivery.of(id, seq, time, game.current(), play);

        int changed = db.sql("""
                INSERT INTO krikbuzz.games AS g (match_id, game_id, first_seq, last_seq, card)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb))
                ON CONFLICT (match_id, game_id) DO UPDATE
                   SET last_seq = EXCLUDED.last_seq, card = EXCLUDED.card
                 WHERE g.last_seq = EXCLUDED.last_seq - 1
                """).params(id, ball.gameId(), seq, seq, json.writeValueAsString(play.game())).update();
        if (changed != 1) throw new IllegalStateException("Game cursor mismatch");

        // One round trip for the immutable attempt, its commentary job and the cursor.
        int advanced = db.sql("""
                WITH ball AS (
                    INSERT INTO krikbuzz.deliveries (match_id, seq, game_id, innings, over_no, payload)
                    VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb))
                    RETURNING match_id, seq, game_id
                ), queued AS (
                    INSERT INTO krikbuzz.commentary(match_id,seq) SELECT match_id,seq FROM ball
                )
                UPDATE krikbuzz.match_streams s SET seq=b.seq, game_id=b.game_id FROM ball b
                WHERE s.id=b.match_id AND s.seq=b.seq-1
                """).params(id, seq, ball.gameId(), ball.innings(), ball.over(), json.writeValueAsString(ball)).update();
        if (advanced != 1) throw new IllegalStateException("Stream cursor mismatch");
        // Synchronous observers may add writes to this same transaction.
        events.publishEvent(ball);
        return ball;
    }

    /** Internal keyset pages. The caller fixes the upper cursor before reading page one. */
    public List<Delivery> page(String id, long since, long through) {
        return db.sql("""
                SELECT payload FROM krikbuzz.deliveries
                 WHERE match_id = ? AND seq > ? AND seq <= ? ORDER BY seq LIMIT 256
                """).params(id, since, through)
                .query((row, i) -> json.readValue(row.getString("payload"), Delivery.class)).list();
    }
}
