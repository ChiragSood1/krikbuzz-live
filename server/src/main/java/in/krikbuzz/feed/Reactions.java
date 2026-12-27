package in.krikbuzz.feed;

import in.krikbuzz.auth.AttemptWindow;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/matches/{id}/reactions")
class Reactions {
    record Key(String match, long game) {}
    record Count(long seq, int kind, long total) {}
    record Reaction(long game, long seq, int kind) {}
    private final Set<Key> dirty = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private final JdbcClient db;
    private final MatchHub hub;
    private final AttemptWindow limits;
    @org.springframework.beans.factory.annotation.Value("${krikbuzz.remote-feed:false}")
    private boolean remote;

    Reactions(JdbcClient db, MatchHub hub, AttemptWindow limits) {
        this.db = db;
        this.hub = hub;
        this.limits = limits;
    }

    @GetMapping
    List<Count> read(@PathVariable String id, @RequestParam long game) {
        return db.sql("""
                SELECT seq,kind,count(*) FROM krikbuzz.deliveries JOIN krikbuzz.reactions USING(match_id,seq)
                WHERE match_id=? AND game_id=? GROUP BY seq,kind ORDER BY seq,kind
                """).params(id,game).query((r,i) -> new Count(r.getLong(1),r.getInt(2),r.getLong(3))).list();
    }

    @PostMapping
    Map<String,Boolean> react(@PathVariable String id, @AuthenticationPrincipal Jwt jwt, @RequestBody Reaction choice) {
        limits.check("react:"+jwt.getSubject(), 30);
        if (choice.kind<0 || choice.kind>5) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        int n = db.sql("""
                INSERT INTO krikbuzz.reactions(match_id,seq,user_id,kind)
                SELECT d.match_id,d.seq,?,? FROM krikbuzz.deliveries d JOIN krikbuzz.match_streams s
                ON s.id=d.match_id AND s.game_id=d.game_id
                WHERE d.match_id=? AND d.game_id=? AND d.seq=? AND d.seq>s.seq-256
                ON CONFLICT DO NOTHING
                """).params(UUID.fromString(jwt.getSubject()),choice.kind,id,choice.game,choice.seq).update();
        if (n==0) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (!remote) dirty.add(new Key(id,choice.game));
        return Map.of("accepted",true);
    }

    @PostConstruct
    void start() {
        if (remote) return;
        worker.scheduleWithFixedDelay(() -> {
            for (var key : Set.copyOf(dirty)) {
                dirty.remove(key);
                try {
                    if (hub.watching(key.match))
                        hub.publishSideEvent(key.match,"reactions",Map.of("game",key.game,"counts",read(key.match,key.game)));
                } catch (RuntimeException unavailable) {
                    dirty.add(key);
                }
            }
        },750,750,TimeUnit.MILLISECONDS);
    }

    @PreDestroy void stop() { worker.shutdownNow(); }
}
