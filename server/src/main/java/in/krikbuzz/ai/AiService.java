package in.krikbuzz.ai;

import java.util.EnumMap;
import java.util.concurrent.*;
import jakarta.annotation.PreDestroy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Service
public class AiService {
    public enum Work { MODERATION, COMMENTARY, QUESTION, SUMMARY }

    private final LanguageModel provider;
    private final EnumMap<Work, ThreadPoolExecutor> workers = new EnumMap<>(Work.class);

    private final InteractiveBudget budget;

    public AiService(LanguageModel provider, InteractiveBudget budget) {
        this.budget = budget;
        this.provider = provider;
        for (Work job : Work.values()) {
            workers.put(job, new ThreadPoolExecutor(0, job == Work.COMMENTARY ? 1 : 6,
                    30, TimeUnit.SECONDS, new SynchronousQueue<>(),
                    Thread.ofPlatform().daemon().name("ai-" + job + "-", 0).factory()));
        }
    }

    public JsonNode request(Work job, String instruction, Object data) {
        Future<JsonNode> task = null;
        try {
            task = workers.get(job).submit(() -> {
                if (provider instanceof HostedModel hosted) {
                    if (!hosted.enabled() || !budget.admit(job)) {
                        throw new IllegalStateException("Hosted AI disabled or daily allowance reached");
                    }
                    return hosted.generate(job, instruction, data);
                }
                return provider.generate(instruction, data);
            });
            var result = task.get(6, TimeUnit.SECONDS);
            if (result != null && result.isObject()) return result;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (RejectedExecutionException | ExecutionException | TimeoutException ignored) {
            // No provider response, user text or credentials in exception messages or application logs.
        } finally {
            if (task != null && !task.isDone()) task.cancel(true);
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "AI temporarily unavailable");
    }

    @PreDestroy
    void stop() {
        workers.values().forEach(ExecutorService::shutdownNow);
    }
}
