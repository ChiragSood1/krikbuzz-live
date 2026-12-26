package in.krikbuzz.feed;

import java.util.Set;
import java.util.concurrent.*;

import in.krikbuzz.prediction.Leaderboard;
import in.krikbuzz.prediction.PredictionService.Changed;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@org.springframework.context.annotation.Profile("!vercel")
class SideUpdates {
    private final MatchHub hub;
    private final Leaderboard board;
    private final Set<String> dirty = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();

    SideUpdates(MatchHub hub, Leaderboard board) {
        this.hub = hub;
        this.board = board;
    }

    @TransactionalEventListener
    void commentary(in.krikbuzz.ai.CommentaryStore.Line line) {
        hub.publishSideEvent(line.matchId(), "commentary", line);
    }

    @TransactionalEventListener
    void chat(in.krikbuzz.chat.ChatStore.Message message) {
        hub.publishSideEvent(message.matchId(), "chat", message);
    }

    @TransactionalEventListener
    void committed(Changed event) {
        if (hub.watching(event.matchId())) dirty.add(event.matchId());
    }

    @PostConstruct
    void start() {
        worker.scheduleWithFixedDelay(this::refresh, 150, 150, TimeUnit.MILLISECONDS);
    }

    private void refresh() {
        for (String id : Set.copyOf(dirty)) {
            dirty.remove(id);
            if (!hub.watching(id)) continue;
            try {
                hub.publishSideEvent(id, "leaderboard", board.read(id, null));
            } catch (RuntimeException failed) {
                dirty.add(id);
                LoggerFactory.getLogger(SideUpdates.class).warn("Leaderboard refresh failed, retrying");
            }
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
