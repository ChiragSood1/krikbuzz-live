package in.krikbuzz.ai;

import java.util.UUID;
import java.util.concurrent.*;
import in.krikbuzz.match.MatchStore;
import in.krikbuzz.match.Outcome;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {"krikbuzz.simulation.enabled=false", "GROQ_API_KEY="})
class CommentaryTest {
    @Test void reservesIndependentDailyInteractiveAllowances() {
        tx.executeWithoutResult(status -> {
            db.update("DELETE FROM krikbuzz.interactive_budget");
            var budget = new InteractiveBudget(org.springframework.jdbc.core.simple.JdbcClient.create(db),1,1);
            org.junit.jupiter.api.Assertions.assertTrue(budget.admit(AiService.Work.MODERATION));
            org.junit.jupiter.api.Assertions.assertFalse(budget.admit(AiService.Work.MODERATION));
            org.junit.jupiter.api.Assertions.assertTrue(budget.admit(AiService.Work.QUESTION));
            status.setRollbackOnly();
        });
    }
    final String id = UUID.randomUUID().toString();
    @Autowired Commentary worker;
    @Autowired CommentaryStore queue;
    @Autowired MatchStore store;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate db;
    @Autowired JsonMapper json;
    @MockitoBean LanguageModel model;

    @BeforeEach
    void init() { db.update("INSERT INTO krikbuzz.match_streams(id) VALUES (?)", id); }

    @AfterEach
    void remove() {
        db.update("DELETE FROM krikbuzz.deliveries WHERE match_id=?",id);
        db.update("DELETE FROM krikbuzz.games WHERE match_id=?",id);
        db.update("DELETE FROM krikbuzz.match_streams WHERE id=?",id);
    }

    @Autowired Digest digest;

    @Test
    void oneBallChaseRetriesInvalidSelectionAndSavesOnlyOnce() throws Exception {
        for (int n=0;n<10;n++) store.append(id,g -> new Outcome(Outcome.Kind.BOWLED,0));
        var end=store.append(id,g -> new Outcome(Outcome.Kind.WIDE,0));
        digest.queue(end);
        when(model.generate(anyString(),any())).thenReturn(json.readTree("{}"),
                json.readTree("{\"finish\":\"A\",\"impact\":\"A\",\"rhythm\":\"B\"}"));
        digest.process(id,Integer.MAX_VALUE);
        assertThat(digest.read(id).getFirst().highlights()).isEmpty();
        db.update("UPDATE krikbuzz.digests SET due=now() WHERE match_id=?",id);
        for (int n=0;n<3;n++) digest.process(id,Integer.MAX_VALUE);
        assertThat(digest.read(id)).hasSize(2);
        assertThat(digest.read(id).getFirst().highlights()).hasSize(3)
                .allMatch(f -> f.ball().seq()==11);
        verify(model,times(3)).generate(anyString(),any());
    }

    void append() { store.append(id,game -> new Outcome(Outcome.Kind.NO_BALL,6)); }
    void expire() { db.update("UPDATE krikbuzz.commentary SET due=now() WHERE match_id=?",id); }

    @Test
    void rollbackRemovesWorkAndLeaseRejectsStaleCompletions() {
        tx.executeWithoutResult(status -> { append(); status.setRollbackOnly(); });
        assertThat(queue.read(id,null)).isEmpty();
        append();
        var first = queue.claim(id,Integer.MAX_VALUE).getFirst();
        assertThat(queue.claim(id,Integer.MAX_VALUE)).isEmpty();
        expire();
        var second = queue.claim(id,Integer.MAX_VALUE).getFirst();
        queue.finish(first,"stale");
        assertThat(queue.read(id,null).getFirst().status()).isEqualTo("RUNNING");
        queue.finish(second,"current");
        queue.finish(second,"duplicate");
        assertThat(queue.read(id,null).getFirst().line()).isEqualTo("current");
    }

    @Test
    void limitsBacklogPerClaimAndHonorsTheSharedHostedBudget() {
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            db.update("DELETE FROM krikbuzz.commentary_budget WHERE day=(now() AT TIME ZONE 'UTC')::date");
            for (int i=0;i<8;i++) append();
            var batch = queue.claim(id,1);
            assertThat(batch).hasSize(6);
            assertThat(batch.getFirst().ball().seq()).isEqualTo(8);
            assertThat(queue.withinBudget(1)).isFalse();
            assertThat(queue.claim(id,1)).isEmpty();
            assertThat(queue.read(id,0L).getFirst().status()).isEqualTo("PENDING");
        });
    }

    @Test
    void thirdAbandonedLeaseBecomesTerminal() {
        append();
        for (int n=1;n<=3;n++) {
            assertThat(queue.claim(id,Integer.MAX_VALUE).getFirst().attempt()).isEqualTo(n);
            expire();
        }
        assertThat(queue.claim(id,Integer.MAX_VALUE)).isEmpty();
        assertThat(queue.read(id,null).getFirst().status()).isEqualTo("FAILED");
    }

    @Test
    void validatesEachSequenceAndStopsAfterThreeBadResponses() throws Exception {
        append();
        append();
        when(model.generate(anyString(),any())).thenReturn(json.readTree("{\"b2\":\"ACTION\",\"b1\":\"Invented 999\"}"),
                json.readTree("{\"b3\":\"ACTION\"}")).thenThrow(new IllegalArgumentException());
        for (int i=0;i<4;i++) { worker.process(id,Integer.MAX_VALUE); expire(); }
        var lines = queue.read(id,0L);
        assertThat(lines).hasSize(2);
        assertThat(lines.getFirst().status()).isEqualTo("FAILED");
        assertThat(lines.getFirst().line()).isNull();
        assertThat(lines.getLast().line()).isEqualTo("No-ball plus 6 off the bat — PUN 14/0");
        verify(model,times(3)).generate(anyString(),any());
    }

    @Test
    void stalledProviderDoesNotBlockAppendsAndTimesOut() throws Exception {
        append();
        var started = new CountDownLatch(1);
        when(model.generate(anyString(),any())).thenAnswer(call -> {
            started.countDown();
            Thread.sleep(10000);
            return json.readTree("{}");
        });
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            var slow = tasks.submit(() -> worker.process(id,Integer.MAX_VALUE));
            assertThat(started.await(2,TimeUnit.SECONDS)).isTrue();
            tasks.submit(this::append).get(2,TimeUnit.SECONDS);
            assertThat(store.cursor(id)).isEqualTo(2);
            slow.get(8,TimeUnit.SECONDS);
            assertThat(queue.read(id,0L).getFirst().status()).isEqualTo("PENDING");
        }
    }
}
