package in.krikbuzz.ai;

import in.krikbuzz.match.Delivery;
import in.krikbuzz.match.MatchStore;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

@RestController
class Digest {
    record Fact(String text, Delivery ball) {}
    record Job(long seq, int attempt) {}
    record Summary(long gameId, int innings, String status, List<Fact> highlights) {}
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private final JdbcClient db;
    private final AiService ai;
    private final JsonMapper json;
    private final MatchStore matches;
    private final TransactionTemplate tx;
    private final int limit;

    Digest(JdbcClient db, AiService ai, JsonMapper json, MatchStore matches, TransactionTemplate tx,
           @Value("${APPLE_MODEL_EXECUTABLE:}") String apple, HostedSettings hosted,
           @Value("${SUMMARY_REQUESTS_PER_DAY:10}") int cap) {
        this.db=db;
        this.ai=ai;
        this.json=json;
        this.matches=matches;
        this.tx=tx;
        limit=!apple.isBlank() ? Integer.MAX_VALUE : !hosted.enabled() ? 0 : cap;
    }

    @EventListener
    public void queue(Delivery d) {
        if (d.inningsComplete()) db.sql("""
                INSERT INTO krikbuzz.digests(match_id,game_id,innings,seq) VALUES(?,?,?,?)
                ON CONFLICT DO NOTHING
                """).params(d.matchId(),d.gameId(),d.innings(),d.seq()).update();
    }

    @Value("${krikbuzz.background-ai:true}")
    private boolean background;

    @PostConstruct
    void start() {
        if (!background) return;
        if (limit>0) timer.scheduleWithFixedDelay(() -> {
            try { process("demo",limit); }
            catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(Digest.class).warn("Summary unavailable, retaining lease");
            }
        },1,5,TimeUnit.SECONDS);
    }

    @PreDestroy
    void stop() { timer.shutdownNow(); }

    void process(String id, int cap) {
        Job job=tx.execute(status -> {
            var found=db.sql("""
                    UPDATE krikbuzz.digests SET attempts=attempts+1,due=now()+interval '30 seconds'
                    WHERE match_id=? AND seq=(SELECT seq FROM krikbuzz.digests WHERE match_id=?
                    AND highlights IS NULL AND attempts<3 AND due<=now()
                    ORDER BY seq DESC LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING seq,attempts AS attempt
                    """).params(id,id).query(Job.class).optional();
            if (found.isEmpty()) return null;
            if (cap!=Integer.MAX_VALUE && db.sql("""
                    INSERT INTO krikbuzz.digest_budget AS b VALUES ((now() AT TIME ZONE 'UTC')::date,1)
                    ON CONFLICT(day) DO UPDATE SET requests=b.requests+1 WHERE b.requests<?
                    """).param(cap).update()==0) {
                status.setRollbackOnly();
                return null;
            }
            return found.get();
        });
        if (job==null) return;
        var balls=db.sql("""
                SELECT d.payload FROM krikbuzz.deliveries d JOIN krikbuzz.digests s USING(match_id,game_id,innings)
                WHERE s.match_id=? AND s.seq=? ORDER BY d.seq
                """).params(id,job.seq()).query((r,i)->json.readValue(r.getString(1),Delivery.class)).list();
        var facts=candidates(balls);
        var choices=new TreeMap<String,Map<String,String>>();
        facts.forEach((key,group)-> {
            var texts=new TreeMap<String,String>();
            group.forEach((code,f)->texts.put(code,f.text()));
            choices.put(key,texts);
        });
        var reply=ai.request(AiService.Work.SUMMARY,
                "Select the most noteworthy cricket fact ID per group. Return only JSON with keys finish, impact, rhythm and values A or B.",
                Map.of("highlights",choices));
        if (reply.size()!=3) return;
        var selected=new ArrayList<Fact>();
        for (var name:List.of("finish","impact","rhythm")) {
            var fact=facts.get(name).get(reply.path(name).asString(""));
            if (fact==null) return;
            selected.add(fact);
        }
        db.sql("""
                UPDATE krikbuzz.digests SET highlights=CAST(? AS jsonb)
                WHERE match_id=? AND seq=? AND attempts=? AND highlights IS NULL
                """).params(json.writeValueAsString(selected),id,job.seq(),job.attempt()).update();
    }

    static Map<String,Map<String,Fact>> candidates(List<Delivery> balls) {
        var end=balls.getLast();
        var s=end.score();
        var peak=Collections.max(balls,Comparator.comparingInt(Delivery::runs));
        var wicket=balls.stream().filter(b->b.wicketType()!=null).findFirst().orElse(peak);
        long boundaries=balls.stream().filter(b->b.batRuns()>=4).count();
        int extras=balls.stream().mapToInt(b->b.runs()-b.batRuns()).sum();
        String total=end.battingTeam()+" "+s.runs()+"/"+s.wickets();
        return Map.of(
            "finish",Map.of("A",new Fact(total+" after "+s.overs()+" overs",end),
                            "B",new Fact(total+" · Run rate "+s.runRate(),end)),
            "impact",Map.of("A",new Fact("Biggest delivery · "+peak.runs()+" runs",peak),
                            "B",wicket.wicketType()!=null ? new Fact("First wicket · "+wicket.wicketType(),wicket)
                            : new Fact("Best return from one ball · "+peak.runs(),peak)),
            "rhythm",Map.of("A",new Fact("Batting boundaries · "+boundaries,end),
                            "B",new Fact("Extras · "+extras,end)));
    }

    @GetMapping("/api/matches/{id}/summaries")
    List<Summary> read(@PathVariable String id) {
        matches.cursor(id);
        return db.sql("""
                SELECT game_id,innings,highlights,attempts,due<=now() FROM krikbuzz.digests
                WHERE match_id=? ORDER BY game_id DESC,innings DESC LIMIT 2
                """).param(id).query((r,i)-> {
                    String raw=r.getString(3);
                    String state=raw!=null ? "Ready" : limit<=0 ? "Paused" :
                            r.getInt(4)>=3 && r.getBoolean(5) ? "Unavailable" : "Pending";
                    return new Summary(r.getLong(1),r.getInt(2),state,
                            raw==null ? List.of() : Arrays.asList(json.readValue(raw,Fact[].class)));
                }).list();
    }
}
