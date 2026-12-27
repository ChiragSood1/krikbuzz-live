package in.krikbuzz.feed;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import in.krikbuzz.match.MatchStore;
import in.krikbuzz.match.Delivery;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.transaction.event.TransactionalEventListener;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.SubProtocolCapable;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

@Component
final class MatchHub extends TextWebSocketHandler implements SubProtocolCapable {
    private static final Logger log = LoggerFactory.getLogger(MatchHub.class);
    private final MatchStore store;
    private final JsonMapper json;
    private final ConcurrentHashMap<String, Room> rooms = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, FanConnection> fans = new ConcurrentHashMap<>();
    private final ScheduledExecutorService dispatcher =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("match-feed").factory());

    MatchHub(MatchStore store, JsonMapper json) {
        this.store = store;
        this.json = json;
    }

    @PostConstruct
    void start() {
        dispatcher.scheduleWithFixedDelay(this::poll, 0, 50, TimeUnit.MILLISECONDS);
    }

    private final AtomicBoolean scheduled = new AtomicBoolean();

    // Hint only. A lost wake-up cannot lose a delivery because the periodic poll remains.
    @TransactionalEventListener
    void wake(Delivery ball) {
        if (watching(ball.matchId()) && scheduled.compareAndSet(false, true)) {
            dispatcher.execute(() -> {
                scheduled.set(false);
                poll();
            });
        }
    }

    @PreDestroy
    void shutdown() {
        dispatcher.shutdownNow();
        fans.values().forEach(f -> f.stop(CloseStatus.GOING_AWAY));
    }

    @Override
    public List<String> getSubProtocols() {
        return List.of(FanConnection.SCORE_PROTOCOL);
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        var params = UriComponentsBuilder.fromUri(session.getUri()).build().getQueryParams();
        String id = params.getFirst("matchId");
        String since = params.getFirst("since");
        try {
            if (id == null || !id.matches("[a-zA-Z0-9_-]{1,80}") || params.get("matchId").size() != 1
                    || since == null || !since.matches("[0-9]{1,19}") || params.get("since").size() != 1) {
                throw new IllegalArgumentException();
            }
            var fan = new FanConnection(session, Long.parseLong(since));
            // The room baseline only seeds the shared tail. Each subscriber reads its own H later.
            rooms.compute(id, (key, room) -> {
                if (room == null) room = new Room(store.cursor(key));
                room.members.add(fan);
                return room;
            });
            fans.put(session.getId(), fan);
            Thread.startVirtualThread(() -> serve(id, session, fan));
        } catch (IllegalArgumentException | ResponseStatusException invalid) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Invalid match or cursor"));
        }
    }

    private void serve(String id, WebSocketSession session, FanConnection fan) {
        try {
            if (session.isOpen()) fan.write(id, store, json);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            log.debug("Closing disconnected feed", failure);
        } finally {
            fans.remove(session.getId(), fan);
            rooms.computeIfPresent(id, (key, room) -> {
                room.members.remove(fan);
                return room.members.isEmpty() ? null : room;
            });
            fan.stop(CloseStatus.SERVER_ERROR);
        }
    }

    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage message) {
        var fan = fans.get(session.getId());
        if (fan != null) fan.pong();
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        var fan = fans.get(session.getId());
        if (fan != null) fan.stop(status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable error) {
        afterConnectionClosed(session, CloseStatus.SERVER_ERROR);
    }

    // Side events are opt-in and share the serialized writer, never the delivery sequence.
    void publishSideEvent(String match, String type, Object payload) {
        if (type.equals("ball") || type.equals("score")) throw new IllegalArgumentException("Reserved type");
        var room = rooms.get(match);
        if (room == null) return;
        var body = json.writeValueAsString(java.util.Map.of("type", type, "data", payload));
        var event = new FanConnection.Frame(0, new TextMessage(body), null);
        room.members.forEach(fan -> fan.offer(event));
    }

    boolean watching(String match) { return rooms.containsKey(match); }

    int connections() {
        return fans.size();
    }

    private void poll() {
        rooms.forEach((id, room) -> {
            try {
                room.update(id);
            } catch (RuntimeException failure) {
                log.warn("Committed feed read failed for {}, retrying from {}", id, room.cursor, failure);
            }
        });
    }

    // One dispatcher owns each room cursor. Reading committed rows also recovers a final
    // delivery when no further simulation or notification ever follows it.
    private final class Room {
        private final Set<FanConnection> members = new CopyOnWriteArraySet<>();
        private long cursor;

        Room(long baseline) {
            cursor = baseline;
        }

        void update(String id) {
            var update = store.tail(id, cursor);
            if (update.isEmpty()) return;
            var latest = update.get().snapshot();
            var page = latest.seq() == cursor + 1 ? List.of(update.get().last())
                    : store.page(id, cursor, latest.seq());
            if (page.isEmpty()) throw new IllegalStateException("Missing committed delivery");
            for (var ball : page) {
                if (ball.seq() != cursor + 1) throw new IllegalStateException("Gap in committed feed");
                var frame = new FanConnection.Frame(ball.seq(), new TextMessage(json.writeValueAsString(ball)),
                        ball.seq() == latest.seq() ? FanConnection.score(json, latest) : null);
                members.forEach(fan -> fan.offer(frame));
                cursor = ball.seq();
            }
        }
    }
}
