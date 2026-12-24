package in.krikbuzz.match;

import java.util.UUID;

import in.krikbuzz.KrikbuzzApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import static in.krikbuzz.match.Outcome.Kind.*;
import static org.assertj.core.api.Assertions.assertThat;

class MatchRestartTest {
    @Test
    void pendingFreeHitAndCursorSurviveAColdApplicationContext() {
        String id = "restart-" + UUID.randomUUID();
        MatchSnapshot saved;
        try (var app = start()) {
            app.getBean(JdbcTemplate.class).update("INSERT INTO krikbuzz.match_streams (id) VALUES (?)", id);
            var store = app.getBean(MatchStore.class);
            for (int i = 0; i < 5; i++) store.append(id, game -> new Outcome(BAT, 0));
            store.append(id, game -> new Outcome(NO_BALL, 1));
            saved = store.snapshot(id);
        }
        try (var app = start()) {
            var db = app.getBean(JdbcTemplate.class);
            try {
                var store = app.getBean(MatchStore.class);
                assertThat(store.snapshot(id)).isEqualTo(saved);
                var sixth = store.append(id, game -> new Outcome(BAT, 4));
                assertThat(sixth.seq()).isEqualTo(7);
                assertThat(sixth.freeHit()).isTrue();
                assertThat(sixth.strikerId()).isEqualTo(saved.strikerId());
                assertThat(sixth.score().overs()).isEqualTo("1.0");
                assertThat(sixth.score().runs()).isEqualTo(6);
                assertThat(store.page(id, 6, 7)).containsExactly(sixth);
            } finally {
                db.update("DELETE FROM krikbuzz.deliveries WHERE match_id = ?", id);
                db.update("DELETE FROM krikbuzz.games WHERE match_id = ?", id);
                db.update("DELETE FROM krikbuzz.match_streams WHERE id = ?", id);
            }
        }
    }

    private ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(KrikbuzzApplication.class)
                .run("--server.port=0", "--krikbuzz.simulation.enabled=false",
                        "--DEMO_ADMIN_EMAIL=", "--DEMO_ADMIN_PASSWORD=");
    }
}
