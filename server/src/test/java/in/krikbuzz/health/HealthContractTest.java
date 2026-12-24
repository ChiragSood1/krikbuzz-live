package in.krikbuzz.health;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "krikbuzz.simulation.enabled=false")
class HealthContractTest {
    @LocalServerPort
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void healthIsPublicAndExact() throws Exception {
        var response = get("/api/health", "application/json");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/json");
        assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-store");
        assertThat(response.body()).isEqualTo("{\"status\":\"ok\"}");
    }

    @Test
    void webSocketRequiresAnUpgrade() throws Exception {
        var response = get("/ws?matchId=demo&since=0", "text/html");
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).doesNotContain("id=\"root\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/unknown", "/ws/unknown"})
    void missingRoutesDoNotServeTheClient(String path) throws Exception {
        assertThat(get(path, "text/html").statusCode()).isEqualTo(404);
    }

    @Test
    void applicationSchemaExistsAfterMigration(@Autowired JdbcTemplate jdbc) {
        assertThat(jdbc.queryForObject("SELECT to_regnamespace('krikbuzz') IS NOT NULL", Boolean.class))
                .isTrue();
    }

    @Test
    void migrationHistoryStaysInPublicOnRestart(@Autowired Flyway flyway) {
        // PostgreSQL can now resolve "$user" to the schema created by V1.
        var restarted = Flyway.configure().configuration(flyway.getConfiguration()).load();
        assertThat(restarted.getConfiguration().getDefaultSchema()).isEqualTo("public");
        assertThat(restarted.migrate().migrationsExecuted).isZero();
    }

    private HttpResponse<String> get(String path, String accept) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .header("Accept", accept)
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
