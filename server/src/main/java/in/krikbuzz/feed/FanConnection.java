package in.krikbuzz.feed;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import in.krikbuzz.match.MatchSnapshot;
import in.krikbuzz.match.MatchStore;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

/** Only the writer thread sends frames. The dispatcher never waits for a network write. */
final class FanConnection {
    static final String SCORE_PROTOCOL = "krikbuzz.score.v1";
    record Frame(long sequence, TextMessage data, TextMessage score) {}

    private final WebSocketSession socket;
    private final ArrayBlockingQueue<Frame> pending = new ArrayBlockingQueue<>(128);
    private final AtomicBoolean stopped = new AtomicBoolean();
    private final boolean wantsScore;
    private volatile long lastPong = System.nanoTime();
    private volatile Thread writer;
    private long sent;

    FanConnection(WebSocketSession socket, long since) {
        this.socket = socket;
        sent = since;
        wantsScore = SCORE_PROTOCOL.equals(socket.getAcceptedProtocol());
    }

    void offer(Frame frame) {
        if (frame.sequence() == 0 && !wantsScore) return;
        if (!stopped.get() && !pending.offer(frame)) stop(CloseStatus.SESSION_NOT_RELIABLE);
    }

    void pong() {
        lastPong = System.nanoTime();
    }

    void stop(CloseStatus status) {
        if (!stopped.compareAndSet(false, true)) return;
        Thread running = writer;
        if (running != null && running != Thread.currentThread()) running.interrupt();
        Thread.startVirtualThread(() -> {
            try {
                if (socket.isOpen()) socket.close(status);
            } catch (IOException ignored) {
                // The peer may already be gone.
            }
        });
    }

    static TextMessage score(JsonMapper json, MatchSnapshot card) {
        return new TextMessage(json.writeValueAsString(Map.of(
                "type", "score", "snapshot", card, "serverTime", Instant.now())));
    }

    void write(String id, MatchStore store, JsonMapper json) throws IOException, InterruptedException {
        writer = Thread.currentThread();
        if (stopped.get()) return;
        // Already subscribed. Anything committed during this read or replay is also queued.
        // Plain clients only need the committed sequence cursor, avoiding 50 redundant JSONB scorecard reads on bursts.
        MatchSnapshot boundary = wantsScore ? store.snapshot(id) : null;
        long boundarySeq = boundary != null ? boundary.seq() : store.cursor(id);
        if (sent > boundarySeq) {
            stop(CloseStatus.POLICY_VIOLATION.withReason("Cursor ahead of stream"));
            return;
        }
        while (sent < boundarySeq && !stopped.get()) {
            var page = store.page(id, sent, boundarySeq);
            if (page.isEmpty()) throw new IOException("Missing replay");
            for (var ball : page) {
                if (stopped.get()) return;
                deliver(new Frame(ball.seq(), new TextMessage(json.writeValueAsString(ball)), null));
            }
        }
        if (stopped.get()) return;
        if (wantsScore) socket.sendMessage(score(json, boundary));
        pong();
        long nextPing = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!stopped.get()) {
            var frame = pending.poll(Math.max(0, nextPing - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (frame != null) deliver(frame);
            long now = System.nanoTime();
            if (now >= nextPing) {
                if (now - lastPong > TimeUnit.SECONDS.toNanos(30)) throw new IOException("Pong timeout");
                socket.sendMessage(new PingMessage());
                nextPing = now + TimeUnit.SECONDS.toNanos(10);
            }
        }
    }

    private void deliver(Frame frame) throws IOException {
        if (frame.sequence() == 0) {
            // Side events have no delivery cursor.
            if (wantsScore) socket.sendMessage(frame.data());
            return;
        }
        if (frame.sequence() <= sent) return;
        if (frame.sequence() != sent + 1) throw new IOException("Noncontiguous delivery");
        socket.sendMessage(frame.data());
        sent = frame.sequence();
        if (wantsScore && frame.score() != null) socket.sendMessage(frame.score());
    }
}
