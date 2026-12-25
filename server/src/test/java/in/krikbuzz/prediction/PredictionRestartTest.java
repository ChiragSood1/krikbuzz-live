package in.krikbuzz.prediction;

import java.util.UUID;
import in.krikbuzz.KrikbuzzApplication;
import in.krikbuzz.match.MatchStore;
import in.krikbuzz.match.Outcome;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

class PredictionRestartTest {
    private ConfigurableApplicationContext boot() {
        return new SpringApplicationBuilder(KrikbuzzApplication.class)
                .run("--server.port=0", "--krikbuzz.simulation.enabled=false",
                        "--DEMO_ADMIN_EMAIL=", "--DEMO_ADMIN_PASSWORD=");
    }

    @Test
    void rebootBeforeAndAfterSettlement() {
        var id = UUID.randomUUID().toString();
        UUID fan;
        try (var app = boot()) {
            var db = app.getBean(JdbcTemplate.class);
            db.update("INSERT INTO krikbuzz.match_streams (id) VALUES (?)", id);
            fan = db.queryForObject("""
                    INSERT INTO krikbuzz.users(email,name,password_hash) VALUES (?, 'Test','disabled') RETURNING id
                    """, UUID.class, id + "@example.test");
            app.getBean(PredictionService.class).submit(id, fan, 1L, 1, 1, "0-5");
            app.getBean(MatchStore.class).append(id, game -> new Outcome(Outcome.Kind.WIDE, 0));
        }
        try (var app = boot()) {
            assertThat(app.getBean(Leaderboard.class).read(id, fan).personal().settled()).isZero();
            var store = app.getBean(MatchStore.class);
            for (int i = 0; i < 6; i++) store.append(id, game -> new Outcome(Outcome.Kind.BAT, 0));
        }
        try (var app = boot()) {
            var standing = app.getBean(Leaderboard.class).read(id, fan);
            assertThat(standing.personal().points()).isEqualTo(10);
            assertThat(standing.history().getFirst().actualRuns()).isOne();
            var db = app.getBean(JdbcTemplate.class);
            db.update("DELETE FROM krikbuzz.predictions WHERE match_id=?", id);
            db.update("DELETE FROM krikbuzz.deliveries WHERE match_id=?", id);
            db.update("DELETE FROM krikbuzz.games WHERE match_id=?", id);
            db.update("DELETE FROM krikbuzz.match_streams WHERE id=?", id);
            db.update("DELETE FROM krikbuzz.users WHERE id=?", fan);
        }
    }
}
