package in.krikbuzz.auth;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import in.krikbuzz.match.CricketEngine;
import in.krikbuzz.match.Delivery;
import in.krikbuzz.match.MatchSimulator;
import in.krikbuzz.match.MatchStore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "krikbuzz.simulation.enabled=false")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthContractTest {
    private static final String SIGNUP = "/api/auth/signup";
    private static final String LOGIN = "/api/auth/login";
    private static final String SIMULATE = "/api/matches/demo/simulate";
    private static final String DOMAIN = "@" + UUID.randomUUID() + ".example";
    private static final String ADMIN = "admin" + DOMAIN;
    private static final String PASSWORD = UUID.randomUUID().toString();

    @DynamicPropertySource
    static void admin(DynamicPropertyRegistry properties) {
        properties.add("DEMO_ADMIN_EMAIL", () -> ADMIN);
        properties.add("DEMO_ADMIN_PASSWORD", () -> PASSWORD);
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired UserRepository users;
    @Autowired MatchSimulator simulator;
    @Autowired MatchStore store;
    @Autowired JwtEncoder encoder;
    @Autowired JwtDecoder decoder;
    @Autowired PasswordEncoder passwords;
    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @AfterAll
    void removeFixtures() {
        http.close();
        db.update("DELETE FROM krikbuzz.users WHERE email LIKE ?", "%" + DOMAIN);
    }

    @Test
    void signupAndLoginUseTheSameAccountAndReturnOnlyPublicFields() {
        String email = "fan" + DOMAIN;
        var signup = post(SIGNUP, signupBody("  " + email.toUpperCase() + " "), null);
        assertThat(signup.statusCode()).isEqualTo(201);
        assertThat(signup.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(signup.headers().firstValue("Set-Cookie")).isEmpty();
        var session = body(signup);
        assertThat(session.propertyNames()).containsExactlyInAnyOrder("token", "user");
        var user = session.get("user");
        assertThat(user.propertyNames()).containsExactlyInAnyOrder("id", "name", "email", "role");
        assertThat(user.get("email").asString()).isEqualTo(email);
        assertThat(user.get("name").asString()).isEqualTo("Asha");
        assertThat(user.get("role").asString()).isEqualTo("fan");
        var jwt = decoder.decode(session.get("token").asString());
        assertThat(jwt.getSubject()).isEqualTo(user.get("id").asString());
        assertThat(jwt.getClaimAsString("role")).isEqualTo("fan");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofHours(1));
        var hash = users.find(email).orElseThrow().hash();
        assertThat(hash.equals(PASSWORD)).isFalse();
        assertThat(passwords.matches(PASSWORD, hash)).isTrue();
        var login = post(LOGIN, Map.of("email", " " + email.toUpperCase(), "password", PASSWORD), null);
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(body(login).get("user")).isEqualTo(user);
        assertThat(body(login).get("token").asString().isBlank()).isFalse();
        assertThat(post(SIGNUP, signupBody(email), null).statusCode()).isEqualTo(409);
    }

    @Test
    void concurrentSignupsHaveOneWinner() {
        String email = "race" + DOMAIN;
        var first = CompletableFuture.supplyAsync(() -> post(SIGNUP, signupBody(email), null));
        var second = post(SIGNUP, signupBody(email.toUpperCase()), null);
        assertThat(java.util.List.of(first.join().statusCode(), second.statusCode()))
                .containsExactlyInAnyOrder(201, 409);
        assertThat(db.queryForObject("SELECT count(*) FROM krikbuzz.users WHERE email = ?", Integer.class, email))
                .isOne();
    }

    @Test
    void badPasswordAndUnknownEmailHaveTheSameStatus() {
        for (String email : new String[] {ADMIN, "unknown" + DOMAIN}) {
            var response = post(LOGIN, Map.of("email", email, "password", UUID.randomUUID().toString()), null);
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(response.body().contains("token")).isFalse();
        }
    }

    @Test
    void rejectsInvalidInputAndRoleInjectionWithoutCreatingAnAccount() {
        String email = "invalid" + DOMAIN;
        for (var request : java.util.List.of(
                Map.of("email", email, "password", PASSWORD, "name", "Fan", "role", "admin"),
                Map.of("email", email, "password", PASSWORD, "name", "   "),
                Map.of("email", email, "password", "short", "name", "Fan"),
                Map.of("email", email, "password", PASSWORD),
                signupBody("invalid"))) {
            var response = post(SIGNUP, request, null);
            assertThat(response.statusCode()).isEqualTo(400);
            assertThat(response.body().contains(PASSWORD)).isFalse();
        }
        assertThat(users.find(email)).isEmpty();
    }

    @Test
    void serverEnforcesSimulatorAccessBeforeRouting() throws Exception {
        var signup = post(SIGNUP, signupBody("viewer" + DOMAIN), null);
        String fan = body(signup).get("token").asString();
        assertThat(post(SIMULATE, Map.of(), null).statusCode()).isEqualTo(401);
        assertThat(post(SIMULATE, Map.of(), fan).statusCode()).isEqualTo(403);
        var admin = post(LOGIN, Map.of("email", ADMIN, "password", PASSWORD), null);
        assertThat(admin.statusCode()).isEqualTo(200);
        assertThat(body(admin).get("user").get("role").asString()).isEqualTo("admin");
        String token = body(admin).get("token").asString();
        String id = "race-" + UUID.randomUUID();
        db.update("INSERT INTO krikbuzz.match_streams (id) VALUES (?)", id);
        try {
            String path = "/api/matches/" + id + "/simulate";
            assertThat(post(path, Map.of(), null).statusCode()).isEqualTo(401);
            assertThat(post(path, Map.of(), fan).statusCode()).isEqualTo(403);
            assertThat(store.cursor(id)).isZero();
            var response = post(path, Map.of(), token);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(body(response).get("seq").asLong()).isOne();
            assertThat(json.readValue(response.body(), Delivery.class)).isEqualTo(store.page(id, 0, 1).getFirst());
            raceAdminAndScheduledWrites(id, path, token);
        } finally {
            db.update("DELETE FROM krikbuzz.deliveries WHERE match_id = ?", id);
            db.update("DELETE FROM krikbuzz.games WHERE match_id = ?", id);
            db.update("DELETE FROM krikbuzz.match_streams WHERE id = ?", id);
        }
    }

    private void raceAdminAndScheduledWrites(String id, String path, String token) throws Exception {
        var gate = new CountDownLatch(1);
        var tasks = new ArrayList<Future<Long>>();
        try (var workers = Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 24; i++) {
                boolean scheduled = i % 2 == 0;
                tasks.add(workers.submit(() -> {
                    gate.await();
                    if (scheduled) return simulator.advance(id).seq();
                    var response = post(path, Map.of(), token);
                    assertThat(response.statusCode()).isEqualTo(200);
                    return body(response).get("seq").asLong();
                }));
            }
            gate.countDown();
            var assigned = new ArrayList<Long>();
            for (var task : tasks) assigned.add(task.get(15, TimeUnit.SECONDS));
            assertThat(assigned).containsExactlyInAnyOrderElementsOf(
                    java.util.stream.LongStream.rangeClosed(2, 25).boxed().toList());
        }
        assertThat(store.cursor(id)).isEqualTo(25);
        var history = store.page(id, 0, 25);
        assertThat(history).hasSize(25);
        var rebuilt = CricketEngine.demo();
        for (Delivery ball : history) {
            rebuilt = CricketEngine.play(rebuilt, ball.outcome()).game();
        }
        assertThat(store.snapshot(id).game()).isEqualTo(rebuilt);
    }

    @Test
    void rejectsMalformedExpiredAndInvalidSignatureTokens() {
        var claims = JwtClaimsSet.builder().issuer(SecurityConfig.ISSUER).subject(UUID.randomUUID().toString())
                .claim("role", "admin").issuedAt(Instant.now().minusSeconds(120))
                .expiresAt(Instant.now().minusSeconds(1)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String expired = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        String valid = body(post(LOGIN, Map.of("email", ADMIN, "password", PASSWORD), null))
                .get("token").asString();
        for (String token : new String[] {"malformed", expired, valid + "invalid"}) {
            assertThat(post(SIMULATE, Map.of(), token).statusCode()).isEqualTo(401);
        }
    }

    @Test
    void inactiveAdminSubjectHasNoSimulatorAuthority() {
        var claims = JwtClaimsSet.builder().issuer(SecurityConfig.ISSUER).subject(UUID.randomUUID().toString())
                .claim("role", "admin").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(120)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        assertThat(post(SIMULATE, Map.of(), token).statusCode()).isEqualTo(403);
    }

    @Test
    void adminConfigurationCannotPromoteAFan() {
        String email = "collision" + DOMAIN;
        assertThat(post(SIGNUP, signupBody(email), null).statusCode()).isEqualTo(201);
        assertThatThrownBy(() -> users.configureAdmin(email, passwords.encode(UUID.randomUUID().toString())))
                .isInstanceOf(IllegalStateException.class);
        var account = users.find(email).orElseThrow();
        assertThat(account.user().role()).isEqualTo("fan");
        assertThat(passwords.matches(PASSWORD, account.hash())).isTrue();
    }

    private Map<String, String> signupBody(String email) {
        return Map.of("email", email, "name", " Asha ", "password", PASSWORD);
    }

    private JsonNode body(HttpResponse<String> response) {
        return json.readTree(response.body());
    }

    private HttpResponse<String> post(String path, Map<String, String> body, String token) {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (token != null) request.header("Authorization", "Bearer " + token);
        return http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString()).join();
    }
}
