package in.krikbuzz.match;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static in.krikbuzz.match.Outcome.Kind.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "krikbuzz.simulation.enabled=false")
class MatchApiTest {
    private final String id = "api-" + UUID.randomUUID();
    private final HttpClient http = HttpClient.newHttpClient();
    @LocalServerPort int port;
    @Autowired MatchStore store;
    @Autowired JdbcTemplate db;
    @Autowired JsonMapper json;

    @BeforeEach
    void createStream() {
        db.update("INSERT INTO krikbuzz.match_streams (id) VALUES (?)", id);
    }

    @AfterEach
    void removeFixture() {
        http.close();
        db.update("DELETE FROM krikbuzz.deliveries WHERE match_id = ?", id);
        db.update("DELETE FROM krikbuzz.games WHERE match_id = ?", id);
        db.update("DELETE FROM krikbuzz.match_streams WHERE id = ?", id);
    }

    @Test
    void publicDemoAndSnapshotNeedNoToken() throws Exception {
        var demo = get("", 200).get(0);
        assertThat(demo.get("id").asString()).isEqualTo("demo");
        assertThat(demo.get("simulated").asBoolean()).isTrue();
        assertThat(demo.get("seq").isIntegralNumber()).isTrue();
        var game = demo.get("game");
        if (demo.get("seq").asLong() == 0 || game.get("first").get("id").asString().equals("RCB")) {
            assertThat(game.get("oversPerInnings").asInt()).isEqualTo(20);
            assertThat(game.get("first").get("id").asString()).isEqualTo("RCB");
            assertThat(game.get("second").get("id").asString()).isEqualTo("MI");
        } else {
            // Existing databases finish their last short game before the replay starts.
            assertThat(game.get("oversPerInnings").asInt()).isEqualTo(5);
            assertThat(game.get("first").get("id").asString()).isIn("PUN", "JAI");
        }
        assertThat(get("/demo", 200).get("id").asString()).isEqualTo("demo");
        assertThat(get("/" + id + "/balls", 200).get("balls").isEmpty()).isTrue();
    }

    @Test
    void snapshotCursorAndExclusiveReplayAgreeThroughAnOpeningWide() throws Exception {
        store.append(id, game -> new Outcome(WIDE, 0));
        var before = get("/" + id, 200);
        assertThat(before.get("seq").asLong()).isOne();
        assertThat(before.get("score").get("overs").asString()).isEqualTo("0.0");
        assertThat(before.get("nextPrediction").get("over").asInt()).isEqualTo(2);
        store.append(id, game -> new Outcome(NO_BALL, 1));
        store.append(id, game -> new Outcome(BAT, 4));
        var replay = get("/" + id + "/balls?since=1", 200);
        assertThat(replay.propertyNames()).containsExactly("balls");
        var balls = replay.get("balls");
        assertThat(balls.size()).isEqualTo(2);
        assertThat(balls.get(0).get("seq").asLong()).isEqualTo(2);
        assertThat(balls.get(0).get("legal").asBoolean()).isFalse();
        assertThat(balls.get(1).get("seq").asLong()).isEqualTo(3);
        assertThat(balls.get(1).get("type").asString()).isEqualTo("ball");
        assertThat(balls.get(1).get("ballInOver").asInt()).isOne();
        assertThat(balls.get(1).get("attemptInOver").asInt()).isEqualTo(3);
        assertThat(balls.get(1).get("freeHit").asBoolean()).isTrue();
        var now = get("/" + id, 200);
        assertThat(now.get("seq").asLong()).isEqualTo(3);
        assertThat(now.get("score")).isEqualTo(balls.get(1).get("score"));
        assertThat(now.get("score").get("runs").asInt()).isEqualTo(7);
        assertThat(get("/" + id + "/balls?since=3", 200).get("balls").isEmpty()).isTrue();
    }

    @Test
    void fullReplayCrossesTheInternalPageLimitAndMultipleGameBoundaries() throws Exception {
        for (int i = 0; i < 260; i++) store.append(id, game -> new Outcome(BAT, 0));
        var balls = get("/" + id + "/balls?since=0", 200).get("balls");
        assertThat(balls.size()).isEqualTo(260);
        for (int i = 0; i < balls.size(); i++) {
            assertThat(balls.get(i).get("seq").asLong()).isEqualTo(i + 1);
            assertThat(balls.get(i).get("gameId").asLong()).isEqualTo(i / 60 + 1);
        }
    }

    @Test
    void rejectsInvalidCursorsAndUnknownStreams() throws Exception {
        get("/" + id + "/balls?since=-1", 400);
        get("/" + id + "/balls?since=abc", 400);
        get("/missing/balls?since=0", 404);
        get("/missing", 404);
    }

    private JsonNode get(String suffix, int expected) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/matches" + suffix);
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json").build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(expected);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/json");
        return json.readTree(response.body());
    }
}
