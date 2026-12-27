package in.krikbuzz.match;

import java.util.concurrent.ThreadLocalRandom;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class MatchSimulator {
    public static final String DEMO = "demo";
    private final MatchStore store;

    MatchSimulator(MatchStore store) {
        this.store = store;
    }

    private static Outcome select(Scorecard game) {
        return WankhedeReplay.recorded(game.first().id()) ? WankhedeReplay.next(game)
                : DeliveryGenerator.select(game, ThreadLocalRandom.current());
    }

    public Delivery advance(String matchId) {
        return store.append(matchId, MatchSimulator::select);
    }

    @Scheduled(fixedDelayString = "${krikbuzz.simulation.poll-ms:2500}")
    void tick() {
        store.appendIfDue(DEMO, MatchSimulator::select);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "krikbuzz.simulation.enabled", matchIfMissing = true)
    @EnableScheduling
    static class Scheduling {}
}
