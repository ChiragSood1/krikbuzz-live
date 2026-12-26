package in.krikbuzz.prediction;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import in.krikbuzz.match.Delivery;
import in.krikbuzz.match.MatchStore;
import in.krikbuzz.match.Outcome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static in.krikbuzz.match.Outcome.Kind.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "krikbuzz.simulation.enabled=false")
class PredictionTest {
    final String id = UUID.randomUUID().toString();
    private final HttpClient http = HttpClient.newHttpClient();
    private final String path = "/api/matches/" + id + "/predictions";
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired PredictionService predictions;
    @Autowired MatchStore store;
    @Autowired TransactionTemplate tx;
    @Autowired JsonMapper json;
    @Autowired Leaderboard board;

    @Test
    void standingsHaveStableTiesDistributionMovementAndPrivateHistory() {
        var empty = board.read(id, null);
        assertThat(empty.rankings()).isEmpty();
        assertThat(empty.community()).allMatch(v -> v.count() == 0 && v.percentage() == 0);
        var second = user("Second");
        predictions.submit(id, fan, 1L, 1, 1, "11+");
        predictions.submit(id, second, 1L, 1, 1, "0-5");
        var open = board.read(id, fan);
        assertThat(open.personal().rank()).isOne();
        assertThat(open.personal().accuracy()).isNull();
        assertThat(open.community()).extracting(Leaderboard.Vote::percentage).containsExactly(50.0, 0.0, 50.0);
        dots(6);
        var scored = board.read(id, second);
        assertThat(scored.personal().rank()).isOne();
        assertThat(scored.personal().movement()).isOne();
        assertThat(scored.personal().accuracy()).isEqualTo(100.0);
        assertThat(scored.history()).hasSize(1);
        assertThat(board.read(id, null).history()).isEmpty();
        predictions.submit(id, second, 1L, 1, 2, "0-5");
        dots(6);
        predictions.submit(id, second, 1L, 1, 3, "6-10");
        dots(6);
        var row = board.read(id, second).personal();
        assertThat(row.bestStreak()).isEqualTo(2);
        assertThat(row.streak()).isZero();
        assertThat(row.points()).isEqualTo(23);
        assertThat(row.accuracy()).isEqualTo(66.7);
        dots(43);
        assertThat(board.read(id, second).rankings()).isEmpty();
        assertThat(board.read(id, second).history()).hasSize(3);
    }
    @Test
    void crowdNeedsFiveAndUniqueIncorrectFavourite() {
        for (int over=1;over<=3;over++) {
            predictions.submit(id,fan,1L,1,over,"0-5");
            for (int i=0;i<(over==1 ? 3 : 4);i++)
                predictions.submit(id,user("Fan"+i),1L,1,over,over==2 && i<2 ? "11+" : "6-10");
            dots(6);
            var pick=board.read(id,fan).history().getFirst();
            assertThat(pick.points()).isEqualTo(10);
            assertThat(pick.crowdWin()).isEqualTo(over==3);
            if (over==3) assertThat(pick.votes()).containsExactly(1,4,0);
        }
    }

    @Autowired Achievements badges;

    @Test
    void awardsArePersistentAndSeparateFromPoints() {
        assertThat(badges.evaluate(id,fan)).allMatch(b -> b.unlockedAt()==null);
        for (int over=1;over<=5;over++) {
            predictions.submit(id,fan,1L,1,over,"0-5");
            for (int i=0;i<5;i++) predictions.submit(id,user("Other"),1L,1,over,"11+");
            dots(6);
        }
        var earned=badges.evaluate(id,fan);
        assertThat(earned).filteredOn(b -> b.unlockedAt()!=null).extracting(Achievements.Badge::code)
                .containsExactly("First innings","Sharp shooter","Cricket oracle","Against the odds","Crowd breaker");
        assertThat(badges.evaluate(id,fan)).isEqualTo(earned);
        assertThat(board.read(id,fan).personal().points()).isEqualTo(50);
        dots(30);
        assertThat(badges.evaluate(id,fan).get(4).unlockedAt()).isNotNull();
    }

    @Autowired Battle battle;

    @Test
    void supportLocksAndUsesOnlyRealGameResults() {
        var jwt=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("fixture")
                .header("alg","test").subject(fan.toString()).build();
        var game=store.snapshot(id).game();
        var choice=new Battle.Choice(game.gameId(),game.first().id());
        battle.support(id,jwt,choice);
        assertThatThrownBy(()->battle.support(id,jwt,new Battle.Choice(1,game.second().id())))
                .isInstanceOf(ResponseStatusException.class);
        predictions.submit(id,fan,1L,1,1,"0-5");
        dots(6);
        assertThat(board.read(id,null).supporting()).isNull();
        assertThat(board.read(id,fan).supporting()).isEqualTo(choice.team());
        assertThat(board.read(id,null).sides()).containsExactly(new Battle.Side(choice.team(),1,1,1,10));
        dots(55);
        assertThat(board.read(id,fan).sides()).isEmpty();
        assertThatThrownBy(()->battle.support(id,jwt,choice)).isInstanceOf(ResponseStatusException.class);
    }

    UUID fan;

    @BeforeEach
    void prepare() {
        db.update("INSERT INTO krikbuzz.match_streams (id) VALUES (?)", id);
        fan = user("First");
    }

    UUID user(String name) {
        return db.queryForObject("""
                INSERT INTO krikbuzz.users(email, name, password_hash) VALUES (?, ?, 'disabled') RETURNING id
                """, UUID.class, UUID.randomUUID() + "@" + id + ".test", name);
    }

    @AfterEach
    void clean() {
        http.close();
        db.update("DELETE FROM krikbuzz.predictions WHERE match_id = ?", id);
        db.update("DELETE FROM krikbuzz.deliveries WHERE match_id = ?", id);
        db.update("DELETE FROM krikbuzz.games WHERE match_id = ?", id);
        db.update("DELETE FROM krikbuzz.match_streams WHERE id = ?", id);
        db.update("DELETE FROM krikbuzz.users WHERE email LIKE ?", "%@" + id + ".test");
    }

    private HttpResponse<String> post(String url, Object data, String token) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + url))
                .header("Content-Type", "application/json").timeout(java.time.Duration.ofSeconds(8));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return http.send(builder.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data))).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String signup() throws Exception {
        var auth = post("/api/auth/signup", Map.of("name", "Fan", "email", "fan@" + id + ".test",
                "password", UUID.randomUUID().toString()), null);
        assertThat(auth.statusCode()).isEqualTo(201);
        return json.readTree(auth.body()).get("token").asString();
    }

    Delivery ball(Outcome.Kind kind, int runs) {
        return store.append(id, game -> new Outcome(kind, runs));
    }

    void dots(int count) {
        for (int i = 0; i < count; i++) ball(BAT, 0);
    }

    private int submit(UUID user) {
        try {
            predictions.submit(id, user, 1L, 1, 1, "6-10");
            return 201;
        } catch (ResponseStatusException e) {
            return e.getStatusCode().value();
        }
    }

    @Test
    void authenticatedExactContractAndConcurrentDoubleClicks() throws Exception {
        var pick = Map.of("innings", 1, "over", 1, "bucket", "6-10");
        assertThat(post(path, pick, null).statusCode()).isEqualTo(401);
        var token = signup();
        for (var invalid : List.of(Map.of("innings", 1, "over", 1, "bucket", "11"),
                Map.of("innings", 1, "over", 1.5, "bucket", "0-5"),
                Map.of("innings", 1, "over", 1, "bucket", "0-5", "userId", fan))) {
            assertThat(post(path, invalid, token).statusCode()).isEqualTo(400);
        }
        assertThat(post(path + "?gameId=2", pick, token).statusCode()).isEqualTo(409);
        assertThat(post(path, Map.of("innings", 2, "over", 1, "bucket", "11+"), token).statusCode()).isEqualTo(409);
        assertThat(post(path, Map.of("innings", 1, "over", 2, "bucket", "11+"), token).statusCode()).isEqualTo(409);
        var ready = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = IntStream.range(0, 8).mapToObj(i -> pool.submit(() -> {
                ready.await();
                return post(path, pick, token).statusCode();
            })).toList();
            ready.countDown();
            var statuses = new java.util.ArrayList<Integer>();
            for (var t : tasks) statuses.add(t.get(12, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(201, 409, 409, 409, 409, 409, 409, 409);
        }
        assertThat(store.cursor(id)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM krikbuzz.predictions WHERE match_id=?", Integer.class, id))
                .isOne();
    }

    @Test
    void distinctFansCanSubmitTogetherAndDatabaseAlsoRejectsDuplicates() throws Exception {
        var users = IntStream.range(0, 10).mapToObj(i -> user("Fan " + i)).toList();
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = users.stream().map(u -> pool.submit(() -> { gate.await(); return submit(u); })).toList();
            gate.countDown();
            for (var r : requests) assertThat(r.get(10, TimeUnit.SECONDS)).isEqualTo(201);
        }
        assertThatThrownBy(() -> db.update("""
                INSERT INTO krikbuzz.predictions SELECT * FROM krikbuzz.predictions WHERE match_id = ? LIMIT 1
                """, id)).isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
    }

    // Prove the competing transaction is actually waiting in PostgreSQL before releasing our lock.
    private void blockedWriter() {
        await().pollInSameThread().atMost(5, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                SELECT EXISTS (SELECT FROM pg_stat_activity WHERE pg_backend_pid() = ANY(pg_blocking_pids(pid)))
                """, Boolean.class));
    }

    @ParameterizedTest
    @EnumSource(value = Outcome.Kind.class, names = {"BAT", "WIDE", "NO_BALL"})
    void openingAttemptGetsLockFirst(Outcome.Kind kind) throws Exception {
        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<Integer> request = tx.execute(status -> {
                ball(kind, 0);
                var waiting = pool.submit(() -> submit(fan));
                blockedWriter();
                return waiting;
            });
            assertThat(request.get(5, TimeUnit.SECONDS)).isEqualTo(409);
            assertThat(submit(fan)).isEqualTo(409);
            assertThat(store.snapshot(id).nextPrediction().over()).isEqualTo(2);
        }
    }

    @ParameterizedTest
    @EnumSource(value = Outcome.Kind.class, names = {"BAT", "WIDE", "NO_BALL"})
    void fanGetsLockFirst(Outcome.Kind kind) throws Exception {
        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<Delivery> request = tx.execute(status -> {
                assertThat(submit(fan)).isEqualTo(201);
                var waiting = pool.submit(() -> ball(kind, 0));
                blockedWriter();
                return waiting;
            });
            assertThat(request.get(5, TimeUnit.SECONDS).seq()).isOne();
            assertThat(submit(user("Late"))).isEqualTo(409);
        }
    }

    @Test
    void extrasSixthBallRollbackAndSettlementRetry() {
        assertThat(submit(fan)).isEqualTo(201);
        ball(WIDE, 0);
        ball(NO_BALL, 2);
        ball(BYE, 1);
        ball(LEG_BYE, 1);
        dots(3);
        tx.executeWithoutResult(status -> {
            ball(BAT, 6);
            status.setRollbackOnly();
        });
        assertThat(result(1, 1, 1)).isEqualTo("PENDING");
        var last = ball(BAT, 0);
        assertThat(predictions.settle(last)).isZero();
        assertThat(result(1, 1, 1)).isEqualTo("SETTLED:6:10");
    }

    private String result(int game, int innings, int over) {
        return db.queryForObject("""
                SELECT concat_ws(':', status, actual_runs, points) FROM krikbuzz.predictions
                WHERE match_id=? AND game_id=? AND innings=? AND over_no=? AND user_id=?
                """, String.class, id, game, innings, over, fan);
    }

    @Test
    void earlyChaseVoidsOnlyUnstartedTargetsAndRolloverUsesNewKey() {
        dots(25);
        predictions.submit(id, fan, 1L, 2, 1, "0-5");
        dots(5);
        assertThat(result(1, 2, 1)).isEqualTo("PENDING");
        dots(1);
        predictions.submit(id, fan, 1L, 2, 2, "11+");
        ball(WIDE, 0);
        assertThat(result(1, 2, 1)).isEqualTo("SETTLED:1:10");
        assertThat(result(1, 2, 2)).isEqualTo("VOID");
        assertThat(submit(fan)).isEqualTo(409);
        predictions.submit(id, fan, 2L, 1, 1, "6-10");
        dots(6);
        assertThat(result(2, 1, 1)).isEqualTo("SETTLED:0:3");
        assertThat(result(1, 2, 1)).isEqualTo("SETTLED:1:10");
    }
}
