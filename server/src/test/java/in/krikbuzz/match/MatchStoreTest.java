package in.krikbuzz.match;

import java.util.ArrayList;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import static in.krikbuzz.match.Outcome.Kind.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = "krikbuzz.simulation.enabled=false")
class MatchStoreTest {
    private final String id = "test-" + UUID.randomUUID();
    @Autowired MatchStore store;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactions;
    @Autowired JsonMapper json;

    @BeforeEach
    void createStream() {
        jdbc.update("INSERT INTO krikbuzz.match_streams (id) VALUES (?)", id);
    }

    @AfterEach
    void removeFixture() {
        jdbc.update("DELETE FROM krikbuzz.deliveries WHERE match_id = ?", id);
        jdbc.update("DELETE FROM krikbuzz.games WHERE match_id = ?", id);
        jdbc.update("DELETE FROM krikbuzz.match_streams WHERE id = ?", id);
    }

    @Test
    void tailPairsOnlyCommittedBallsWithTheMatchingCardAndQueue() {
        assertThat(store.tail(id, 0)).isEmpty();
        var first = store.append(id, g -> new Outcome(WIDE, 0));
        transactions.executeWithoutResult(tx -> {
            store.append(id, g -> new Outcome(BAT, 6));
            tx.setRollbackOnly();
        });
        var tail = store.tail(id, 0).orElseThrow();
        assertThat(tail.last()).isEqualTo(first);
        assertThat(tail.snapshot()).isEqualTo(store.snapshot(id));
        assertThat(store.tail(id, first.seq())).isEmpty();
        assertThat(jdbc.queryForList("SELECT seq FROM krikbuzz.commentary WHERE match_id=?", Long.class, id))
                .containsExactly(first.seq());
    }

    @Test
    void onlyOneWorkerClaimsEachDueTickAndFailureReleasesIt() throws Exception {
        assertThatThrownBy(() -> store.appendIfDue(id, game -> { throw new IllegalStateException(); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(store.cursor(id)).isZero();
        try (var pool = Executors.newFixedThreadPool(6)) {
            var start = new CountDownLatch(1);
            var attempts = new ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int i=0;i<6;i++) attempts.add(pool.submit(() -> {
                start.await();
                return store.appendIfDue(id, game -> new Outcome(BAT,1));
            }));
            start.countDown();
            int winners = 0;
            for (var attempt : attempts) if (attempt.get(5,TimeUnit.SECONDS)) winners++;
            assertThat(winners).isOne();
        }
        assertThat(store.cursor(id)).isOne();
        jdbc.update("UPDATE krikbuzz.match_streams SET tick_due=now() WHERE id=?",id);
        assertThat(store.appendIfDue(id,game -> new Outcome(WIDE,0))).isTrue();
        assertThat(store.cursor(id)).isEqualTo(2);
    }

    @Test
    void committedHistoryRebuildsEveryEventAcrossGamesAndInternalPages() {
        var random = new Random(90210);
        var committed = new ArrayList<Delivery>();
        for (int i = 0; i < 310; i++) {
            committed.add(store.append(id, game -> DeliveryGenerator.select(game, random)));
        }
        var snapshot = store.snapshot(id);
        assertThat(snapshot.seq()).isEqualTo(310);
        store.append(id, game -> new Outcome(WIDE, 0));
        var replay = new ArrayList<>(store.page(id, 0, snapshot.seq()));
        assertThat(replay).hasSize(256);
        replay.addAll(store.page(id, replay.getLast().seq(), snapshot.seq()));
        assertThat(replay).isEqualTo(committed);
        var state = CricketEngine.demo();
        long seq = 0;
        for (Delivery ball : replay) {
            var ready = CricketEngine.ready(state);
            var play = CricketEngine.play(ready, ball.outcome());
            assertThat(ball).isEqualTo(Delivery.of(id, ++seq, ball.createdAt(), ready.current(), play));
            state = play.game();
        }
        assertThat(state.gameId()).isGreaterThan(4);
        assertThat(MatchSnapshot.of(id, seq, state)).isEqualTo(snapshot);
        assertThat(store.page(id, snapshot.seq(), store.cursor(id))).hasSize(1);
    }

    @Test
    void rollbackRemovesCardBallAndCursorAndReusesTheSequence() {
        var before = store.snapshot(id);
        transactions.executeWithoutResult(tx -> {
            store.append(id, game -> new Outcome(BAT, 4));
            assertThat(store.cursor(id)).isOne();
            tx.setRollbackOnly();
        });
        assertThat(store.snapshot(id)).isEqualTo(before);
        assertThat(store.page(id, 0, 1)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM krikbuzz.games WHERE match_id = ?", Long.class, id))
                .isZero();
        assertThat(store.append(id, game -> new Outcome(WIDE, 0)).seq()).isOne();
    }

    @Test
    void readersNeverObserveAnUncommittedDelivery() throws Exception {
        var written = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var writer = executor.submit(() -> transactions.executeWithoutResult(tx -> {
                store.append(id, game -> new Outcome(BAT, 6));
                written.countDown();
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) throw new AssertionError("Reader timeout");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(e);
                }
            }));
            try {
                assertThat(written.await(5, TimeUnit.SECONDS)).isTrue();
                var before = store.snapshot(id);
                assertThat(before.seq()).isZero();
                assertThat(before.score().runs()).isZero();
                assertThat(store.page(id, 0, 1)).isEmpty();
            } finally {
                release.countDown();
            }
            writer.get(5, TimeUnit.SECONDS);
        }
        assertThat(store.snapshot(id).score().runs()).isEqualTo(6);
        assertThat(store.cursor(id)).isOne();
    }

    @Test
    void winningExtraArchivesTheGameAndNextDeliveryContinuesTheStream() {
        for (int n = 0; n < 30; n++) store.append(id, game -> new Outcome(BAT, 0));
        var last = store.page(id, 29, 30).getFirst();
        assertThat(last.innings()).isOne();
        assertThat(last.inningsComplete()).isTrue();
        assertThat(last.score().overs()).isEqualTo("5.0");
        assertThat(store.snapshot(id).innings()).isEqualTo(2);
        var win = store.append(id, game -> new Outcome(NO_BALL, 4));
        assertThat(win.runs()).isOne();
        assertThat(win.batRuns()).isZero();
        assertThat(win.result().by()).isEqualTo(Scorecard.Finish.WICKETS);
        var finished = store.snapshot(id);
        var next = store.append(id, game -> new Outcome(WIDE, 0));
        assertThat(next.seq()).isEqualTo(32);
        assertThat(next.gameId()).isEqualTo(2);
        assertThat(next.over()).isOne();
        assertThat(next.innings()).isOne();
        String archived = jdbc.queryForObject("""
                SELECT card FROM krikbuzz.games WHERE match_id = ? AND game_id = 1 AND last_seq = 31
                """, String.class, id);
        assertThat(json.readValue(archived, Scorecard.class)).isEqualTo(finished.game());
    }
}
