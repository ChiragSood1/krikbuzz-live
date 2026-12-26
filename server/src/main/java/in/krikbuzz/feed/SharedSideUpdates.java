package in.krikbuzz.feed;

import in.krikbuzz.ai.CommentaryStore;
import in.krikbuzz.chat.ChatStore;
import in.krikbuzz.prediction.Leaderboard;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import static in.krikbuzz.match.MatchSimulator.DEMO;

/** One poll per active replica, independent of the ordered delivery cursor. */
@Component
@Profile("vercel")
final class SharedSideUpdates {
    private record Versions(long game, long board, long chat, long commentary, long reactions) {}
    private final ScheduledExecutorService reader = Executors.newSingleThreadScheduledExecutor();
    private final JdbcClient db;
    private final MatchHub hub;
    private final Leaderboard board;
    private final ChatStore chat;
    private final CommentaryStore commentary;
    private final Reactions reactions;
    private Versions last;
    private long chatCursor;
    private final Map<Long, CommentaryStore.Line> recent = new HashMap<>();

    SharedSideUpdates(JdbcClient db, MatchHub hub, Leaderboard board, ChatStore chat,
                      CommentaryStore commentary, Reactions reactions) {
        this.db = db;
        this.hub = hub;
        this.board = board;
        this.chat = chat;
        this.commentary = commentary;
        this.reactions = reactions;
    }

    @PostConstruct
    void start() {
        reader.scheduleWithFixedDelay(this::refresh, 0, 500, TimeUnit.MILLISECONDS);
    }

    private void refresh() {
        if (!hub.watching(DEMO)) {
            last = null;
            recent.clear();
            return;
        }
        try {
            var next = db.sql("""
                SELECT s.game_id,s.board_version,coalesce(c.last_id,0),
                       coalesce(v.commentary,0),coalesce(v.reactions,0)
                FROM krikbuzz.match_streams s
                LEFT JOIN krikbuzz.chat_rooms c ON c.match_id=s.id
                LEFT JOIN krikbuzz.feed_versions v ON v.match_id=s.id WHERE s.id=?
                """).param(DEMO).query((r,i) -> new Versions(r.getLong(1),r.getLong(2),
                    r.getLong(3),r.getLong(4),r.getLong(5))).single();
            if (last == null || next.board != last.board || next.game != last.game)
                hub.publishSideEvent(DEMO, "leaderboard", board.read(DEMO, null));
            if (last == null || next.game != last.game || next.reactions != last.reactions)
                hub.publishSideEvent(DEMO, "reactions", Map.of("game", next.game,
                        "counts", reactions.read(DEMO, next.game)));
            // HTTP hydrates history. Cover the initial subscription race with a bounded overlap.
            if (last == null) chatCursor = Math.max(0, next.chat - 10);
            if (next.chat > chatCursor) {
                for (var message : chat.history(DEMO, chatCursor)) {
                    hub.publishSideEvent(DEMO, "chat", message);
                    chatCursor = message.id();
                }
            }
            if (last == null || next.commentary != last.commentary) {
                var lines = commentary.read(DEMO, null);
                var seen = new HashSet<Long>();
                for (var line : lines) {
                    seen.add(line.seq());
                    if (!line.equals(recent.put(line.seq(), line)) && (last != null || seen.size() <= 10)
                            && Set.of("READY", "FAILED").contains(line.status()))
                        hub.publishSideEvent(DEMO, "commentary", line);
                }
                recent.keySet().retainAll(seen);
            }
            last = next;
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger(getClass()).warn("Shared feed refresh failed, retrying", failure);
        }
    }

    @PreDestroy void stop() { reader.shutdownNow(); }
}
