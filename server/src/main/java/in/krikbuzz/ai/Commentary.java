package in.krikbuzz.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import in.krikbuzz.match.Delivery;
import in.krikbuzz.match.MatchStore;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Commentary {
    private static final String PROMPT = """
            Write cricket commentary by selecting one phrasing per delivery. Return a JSON object
            with exactly the supplied b-sequence keys and one string per key. Choose ACTION to
            lead with a striking outcome, SCORE to lead with the updated total, or CONTEXT to
            highlight a chase or the over. Vary the focus. Never write free text.
            """;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private final CommentaryStore store;
    private final MatchStore matches;
    private final AiService ai;
    private final boolean local;
    private final int budget;

    Commentary(CommentaryStore store, MatchStore matches, AiService ai,
               HostedSettings hosted, @Value("${APPLE_MODEL_EXECUTABLE:}") String path,
               @Value("${COMMENTARY_REQUESTS_PER_DAY:50}") int budget) {
        this.store = store;
        this.matches = matches;
        this.ai = ai;
        local = !path.isBlank();
        this.budget = local ? Integer.MAX_VALUE : !hosted.enabled() ? 0 : budget;
    }

    record History(boolean enabled, List<CommentaryStore.Line> lines) {}

    @GetMapping("/api/matches/{id}/commentary")
    History history(@PathVariable String id, @RequestParam(required = false) Long since) {
        matches.cursor(id);
        if (since != null && since < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return new History(budget > 0 && (local || store.withinBudget(budget)), store.read(id, since));
    }

    @Value("${krikbuzz.background-ai:true}")
    private boolean background;

    @PostConstruct
    void start() {
        if (!background) return;
        if (budget > 0) timer.scheduleWithFixedDelay(() -> {
            try {
                if (local || store.withinBudget(budget)) process("demo", budget);
            } catch (RuntimeException error) {
                LoggerFactory.getLogger(Commentary.class).warn("Commentary queue temporarily unavailable");
            }
        }, 1, local ? 1 : 8, TimeUnit.SECONDS);
    }

    @PreDestroy
    void stop() { timer.shutdownNow(); }

    void process(String match, int limit) {
        var jobs = store.claim(match,limit);
        if (jobs.isEmpty()) return;
        var input = new LinkedHashMap<String,Object>();
        for (var job : jobs) {
            var d = job.ball();
            input.put("b"+d.seq(), Map.of("kind",d.outcome().kind(),"runs",d.runs(),
                    "over",d.over(),"total",d.score().runs(),"chase",d.innings()==2));
        }
        var lines = new LinkedHashMap<Long,String>();
        try {
            var result = ai.request(AiService.Work.COMMENTARY, PROMPT, Map.of("balls", input));
            if (result.size() == jobs.size()) {
                for (var j : jobs) {
                    var d = j.ball();
                    lines.put(d.seq(), render(d,result.path("b"+d.seq()).asString("")));
                }
            }
        } catch (ResponseStatusException unavailable) {
            // Every claimed job follows the same bounded retry path on an outage.
        }
        for (var j : jobs) store.finish(j,lines.get(j.ball().seq()));
    }

    static String render(Delivery d, String style) {
        String outcome = switch (d.outcome().kind()) {
            case BAT -> switch (d.batRuns()) {
                case 0 -> "Dot ball";
                case 1 -> "A single";
                case 4 -> "Four!";
                case 6 -> "Six!";
                default -> d.runs() + " runs";
            };
            case NO_BALL -> "No-ball plus " + d.batRuns() + " off the bat";
            case WIDE -> d.runs() == 1 ? "Wide" : d.runs() + " wides";
            case BYE -> d.runs() == 1 ? "A bye" : d.runs() + " byes";
            case LEG_BYE -> d.runs() == 1 ? "A leg bye" : d.runs() + " leg byes";
            case BOWLED -> "Bowled!";
            case CAUGHT -> "Caught!";
            case LBW -> "Out LBW";
        };
        String total = d.battingTeam() + " " + d.score().runs() + "/" + d.score().wickets();
        String context = d.inningsComplete() ? "Innings closed at " + total
                : d.innings()==2 ? d.score().runsNeeded() + " needed off " + d.score().ballsRemaining()
                : "Over " + d.over() + " · " + total;
        return switch (style) {
            case "ACTION" -> outcome + " — " + total;
            case "SCORE" -> total + " after " + d.score().overs() + " overs · " + outcome;
            case "CONTEXT" -> outcome + " · " + context;
            default -> null;
        };
    }
}
