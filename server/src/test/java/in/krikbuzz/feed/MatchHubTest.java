package in.krikbuzz.feed;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import in.krikbuzz.match.Delivery;
import in.krikbuzz.match.MatchStore;
import in.krikbuzz.match.Outcome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "krikbuzz.simulation.enabled=false")
class MatchHubTest {
    @Autowired MatchHub hub;
    @Autowired MatchStore store;
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate tx;
    @Autowired JsonMapper json;
    @LocalServerPort int port;
    private final String id = UUID.randomUUID().toString();
    private final String other = UUID.randomUUID().toString();
    private final HttpClient http = HttpClient.newHttpClient();
    private final List<WebSocket> sockets = new ArrayList<>();

    @BeforeEach
    void prepare() {
        for (String key : List.of(id, other)) db.update("INSERT INTO krikbuzz.match_streams (id) VALUES (?)", key);
    }

    @AfterEach
    void cleanup() {
        sockets.forEach(WebSocket::abort);
        http.close();
        await().until(() -> hub.connections() == 0);
        for (String key : List.of(id, other)) {
            db.update("DELETE FROM krikbuzz.deliveries WHERE match_id = ?", key);
            db.update("DELETE FROM krikbuzz.games WHERE match_id = ?", key);
            db.update("DELETE FROM krikbuzz.match_streams WHERE id = ?", key);
        }
    }

    private Delivery dot(String match) {
        return store.append(match, card -> new Outcome(Outcome.Kind.BAT, 0));
    }

    private URI uri(String match, long since) {
        return URI.create("ws://127.0.0.1:" + port + "/ws?matchId=" + match + "&since=" + since);
    }

    private final class Listener implements WebSocket.Listener {
        final BlockingQueue<Delivery> events = new LinkedBlockingQueue<>();
        final StringBuilder partial = new StringBuilder();
        final WebSocket socket;

        Listener(String match, long since) {
            socket = http.newWebSocketBuilder().buildAsync(uri(match, since), this).join();
            sockets.add(socket);
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                events.add(json.readValue(partial.toString(), Delivery.class));
                partial.setLength(0);
            }
            ws.request(1);
            return null;
        }

        Delivery next() throws InterruptedException {
            return events.poll(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void replayFromZeroThenReconnectAcrossBothBoundariesAndIsolateRooms() throws Exception {
        for (int i = 0; i < 29; i++) dot(id);
        var first = new Listener(id, 0);
        for (int i = 1; i <= 29; i++) assertThat(first.next().seq()).isEqualTo(i);
        first.socket.abort();
        for (int i = 0; i < 240; i++) dot(id);
        var second = new Listener(id, 29);
        assertThat(second.next().inningsComplete()).isTrue();
        assertThat(second.next().innings()).isEqualTo(2);
        second.socket.abort();
        var resumed = new Listener(id, 31);
        var parallel = new Listener(other, 0);
        var independent = dot(other);
        for (long i = 32; i <= 269; i++) {
            var event = resumed.next();
            assertThat(event.seq()).isEqualTo(i);
            assertThat(event.gameId()).isEqualTo((i - 1) / 60 + 1);
        }
        assertThat(parallel.next()).isEqualTo(independent);
        var following = dot(id);
        assertThat(resumed.next()).isEqualTo(following);
        assertThat(parallel.events).isEmpty();
    }

    @Test
    void rolledBackBallIsInvisibleAndTheFinalCommittedBallNeedsNoSuccessor() throws Exception {
        var fan = new Listener(id, 0);
        await().until(() -> hub.connections() == 1);
        tx.executeWithoutResult(status -> {
            dot(id);
            try {
                assertThat(fan.events.poll(300, TimeUnit.MILLISECONDS)).isNull();
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
            status.setRollbackOnly();
        });
        var committed = store.append(id, game -> new Outcome(Outcome.Kind.BAT, 4));
        assertThat(fan.next()).isEqualTo(committed);
        assertThat(fan.events).isEmpty();
    }

    @Test
    void commit53WhileReplayIsBlockedThenDeliver54Live() throws Exception {
        for (int i = 1; i <= 52; i++) dot(id);
        var live = new Listener(id, 52);
        var gate = new CountDownLatch(1);
        var received = new LinkedBlockingQueue<Long>();
        var blocked = mock(WebSocketSession.class);
        when(blocked.getId()).thenReturn("paused");
        when(blocked.getUri()).thenReturn(uri(id, 45));
        when(blocked.isOpen()).thenReturn(true);
        doAnswer(call -> {
            TextMessage frame = call.getArgument(0);
            long seq = json.readTree(frame.getPayload()).get("seq").asLong();
            received.add(seq);
            if (seq == 46 && !gate.await(5, TimeUnit.SECONDS)) throw new AssertionError("Timeout");
            return null;
        }).when(blocked).sendMessage(any(TextMessage.class));
        hub.afterConnectionEstablished(blocked);
        try {
            assertThat(received.poll(5, TimeUnit.SECONDS)).isEqualTo(46);
            var ball = dot(id);
            assertThat(live.next()).isEqualTo(ball);
            gate.countDown();
            for (long n = 47; n <= 53; n++) assertThat(received.poll(5, TimeUnit.SECONDS)).isEqualTo(n);
            dot(id);
            assertThat(received.poll(5, TimeUnit.SECONDS)).isEqualTo(54);
            assertThat(received).isEmpty();
        } finally {
            gate.countDown();
            hub.afterConnectionClosed(blocked, CloseStatus.NORMAL);
        }
    }
}
