package in.krikbuzz.auth;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public final class AttemptWindow {
    private record Bucket(long start, int count) {}
    private final Map<String,Bucket> buckets = new HashMap<>();
    private static final long MINUTE = TimeUnit.MINUTES.toNanos(1);

    public void check(String key, int limit) {
        check(key, limit, System.nanoTime());
    }

    synchronized void check(String key, int limit, long now) {
        Bucket b = buckets.get(key);
        if (b == null && buckets.size() >= 10000) {
            buckets.values().removeIf(old -> now - old.start >= MINUTE);
            if (buckets.size() >= 10000) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        if (b == null || now - b.start >= MINUTE) b = new Bucket(now, 0);
        if (b.count >= limit) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        buckets.put(key, new Bucket(b.start, b.count + 1));
    }
}
