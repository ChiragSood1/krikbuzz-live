package in.krikbuzz.ask;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import in.krikbuzz.match.Delivery;
import in.krikbuzz.match.MatchSnapshot;
import in.krikbuzz.match.Scorecard;
import in.krikbuzz.match.Scorecard.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
class Scorebook {
    record Evidence(long seq, int innings, int over, int attempt, String bowler, String batter,
                    String outcome, int runs, int batRuns, String score) {}
    record Answer(String answer, long asOfSeq, long gameId, List<Evidence> evidence) {}
    private final JdbcClient db;
    private final JsonMapper json;

    Scorebook(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    Answer refuse(MatchSnapshot snapshot, String reason) {
        return new Answer(reason,snapshot.seq(),snapshot.game().gameId(),List.of());
    }

    Answer answer(MatchSnapshot snapshot, Question query) {
        long gameId = snapshot.game().gameId();
        if (query.intent()==Question.Intent.PREVIOUS_RESULT) {
            if (gameId==1) return refuse(snapshot,"There is no previous game yet.");
            gameId--;
        }
        // Games append monotonically. A completed game cannot change, and the cursor pins the live one.
        var balls = db.sql("""
                SELECT payload FROM krikbuzz.deliveries
                WHERE match_id=? AND game_id=? AND seq<=? ORDER BY seq
                """).params(snapshot.id(),gameId,snapshot.seq())
                .query((r,i) -> json.readValue(r.getString(1), Delivery.class)).list();
        var facts = new Facts(snapshot, gameId, balls);
        return facts.calculate(query);
    }

    private record Over(int innings, int number) {
        String label() { return "I" + innings + " over " + number; }
        static Over of(Delivery ball) { return new Over(ball.innings(),ball.over()); }
    }

    private static final class Facts {
        final MatchSnapshot snapshot;
        final Scorecard game;
        final long gameId;
        final List<Delivery> balls;
        final Map<String,String> names;

        Facts(MatchSnapshot snapshot, long gameId, List<Delivery> balls) {
            this.snapshot = snapshot;
            this.game = snapshot.game();
            this.gameId = gameId;
            this.balls = balls;
            names = Stream.concat(game.first().players().stream(),game.second().players().stream())
                    .collect(Collectors.toMap(Player::id,Player::name));
        }

        Answer result(String text, List<Delivery> proof) {
            return new Answer(text,snapshot.seq(),gameId,proof.stream().map(b ->
                    new Evidence(b.seq(),b.innings(),b.over(),b.attemptInOver(),names.get(b.bowlerId()),
                            names.get(b.strikerId()),b.outcome().kind().name(),b.runs(),b.batRuns(),
                            b.score().runs()+"/"+b.score().wickets())).toList());
        }

        Answer empty(String text) { return result(text,List.of()); }
        List<Delivery> filter(Predicate<Delivery> predicate) { return balls.stream().filter(predicate).toList(); }
        String list(List<String> ids) { return ids.stream().map(names::get).collect(Collectors.joining(", ")); }

        String count(long number, String singular, String plural) {
            return number+" "+(number==1 ? singular : plural);
        }

        Answer calculate(Question q) {
            if (balls.isEmpty()) return empty("No deliveries recorded yet.");
            var current = game.current();
            var score = current.score();
            var innings = filter(d -> d.innings()==snapshot.innings());
            var batting = game.innings().stream().flatMap(i -> i.batting().stream())
                    .filter(b -> b.ballsFaced()>0).toList();
            var bowling = game.innings().stream().flatMap(i -> i.bowling().stream()).toList();
            return switch (q.intent()) {
                case TOP_SCORER -> {
                    if (batting.isEmpty()) yield empty("No batter has faced a ball yet.");
                    int max = batting.stream().mapToInt(Batter::runs).max().orElseThrow();
                    var ids = batting.stream().filter(b -> b.runs()==max).map(Batter::playerId).toList();
                    yield result("Top score in this game — "+list(ids)+" with "+count(max,"run","runs")+".",
                            filter(d -> ids.contains(d.strikerId())));
                }
                case MOST_WICKETS -> {
                    int max = bowling.stream().mapToInt(Bowler::wickets).max().orElse(0);
                    if (max==0) yield result("No wickets in this game yet.",balls);
                    var ids = bowling.stream().filter(b -> b.wickets()==max).map(Bowler::playerId).toList();
                    yield result("Most wickets in this game — "+list(ids)+" with "+max+".",
                            filter(d -> d.wicketType()!=null && ids.contains(d.bowlerId())));
                }
                case BEST_ECONOMY -> {
                    var qualified = bowling.stream().filter(b -> b.legalBalls()>0).toList();
                    if (qualified.isEmpty()) yield empty("No legal deliveries yet.");
                    var best = Collections.min(qualified,Comparator.comparingDouble(b -> (double)b.runs()/b.legalBalls()));
                    var ids = qualified.stream().filter(b -> b.runs()*best.legalBalls()==best.runs()*b.legalBalls())
                            .map(Bowler::playerId).toList();
                    yield result("Best economy in this game — "+list(ids)+" at "+best.economy()+" runs per over.",
                            filter(d -> ids.contains(d.bowlerId())));
                }
                case PLAYER_RUNS, SIXES -> {
                    var player = q.player();
                    var stats = batting.stream().filter(b -> b.playerId().equals(player.id())).findFirst();
                    if (stats.isEmpty()) yield empty(player.name()+" has not faced a ball in this game.");
                    var b = stats.get();
                    String value = q.intent()==Question.Intent.SIXES ? count(b.sixes(),"six","sixes") : count(b.runs(),"run","runs");
                    yield result(player.name()+" — "+value+" from "+count(b.ballsFaced(),"ball","balls")+".",
                            filter(d -> d.strikerId().equals(player.id())));
                }
                case SCORE -> result(current.battingTeam()+" "+score.runs()+"/"+score.wickets()
                        +" after "+score.overs()+" overs in innings "+snapshot.innings()+".",innings);
                case WICKETS -> result(count(score.wickets(),"wicket","wickets")+" in innings "+snapshot.innings()+".",
                        innings.stream().filter(d -> d.wicketType()!=null).toList());
                case REQUIRED_RATE, RUNS_NEEDED -> {
                    if (score.target()==null) yield empty("The chase has not started.");
                    if (game.result()!=null) yield empty("The game is complete. There is no active chase.");
                    yield result(score.runsNeeded()+" needed off "+score.ballsRemaining()+" balls. Required run rate "
                            +score.requiredRunRate()+". Target "+score.target()+".",balls);
                }
                case PARTNERSHIP -> {
                    if (game.result()!=null) yield empty("No current partnership. The game has ended.");
                    var p = current.partnerships().getLast();
                    yield result(list(List.of(p.batterA(),p.batterB()))+" — "+count(p.runs(),"run","runs")+" in "
                            +count(p.legalBalls(),"legal ball","legal balls")+" together.",innings.stream().filter(d ->
                            Set.of(d.strikerId(),d.nonStrikerId()).containsAll(List.of(p.batterA(),p.batterB()))).toList());
                }
                case BOUNDARIES -> {
                    int fours = batting.stream().mapToInt(Batter::fours).sum();
                    int sixes = batting.stream().mapToInt(Batter::sixes).sum();
                    yield result(count(fours+sixes,"batting boundary","batting boundaries")+" this game ("
                            +count(fours,"four","fours")+", "+count(sixes,"six","sixes")+").",
                            filter(d -> d.batRuns()>=4));
                }
                case EXPENSIVE_OVER, RECENT_OVERS -> overs(q);
                case PREVIOUS_RESULT -> {
                    var finish = balls.getLast().result();
                    if (finish==null) yield empty("Previous result unavailable.");
                    String winner = game.first().id().equals(finish.winner()) ? game.first().name() : game.second().name();
                    String line = finish.by()==Finish.TIE ? "tied" : winner+" won by "
                            +(finish.by()==Finish.RUNS ? count(finish.margin(),"run","runs")
                                    : count(finish.margin(),"wicket","wickets"));
                    yield result("Game "+gameId+" — "+line+".",balls);
                }
                case REFUSE -> empty(Question.UNSUPPORTED);
            };
        }

        Answer overs(Question q) {
            var totals = new LinkedHashMap<Over,Integer>();
            for (var ball : balls) totals.merge(Over.of(ball),ball.runs(),Integer::sum);
            if (q.intent()==Question.Intent.EXPENSIVE_OVER) {
                int high = Collections.max(totals.values());
                var leaders = totals.keySet().stream().filter(o -> totals.get(o)==high).toList();
                return result("Most expensive so far — "+leaders.stream().map(Over::label)
                        .collect(Collectors.joining(", "))+" with "+count(high,"run","runs")+" (partial overs included).",
                        filter(d -> leaders.contains(Over.of(d))));
            }
            var latest = totals.keySet().stream().skip(Math.max(0, totals.size()-q.overs())).toList();
            String recap = latest.stream().map(o -> {
                long wickets = balls.stream().filter(d -> Over.of(d).equals(o) && d.wicketType()!=null).count();
                return o.label()+" — "+count(totals.get(o),"run","runs")+", "+count(wickets,"wicket","wickets");
            }).collect(Collectors.joining(". "));
            return result("Latest "+count(latest.size(),"over","overs")+" including partials. "+recap+".",
                    filter(d -> latest.contains(Over.of(d))));
        }
    }
}
