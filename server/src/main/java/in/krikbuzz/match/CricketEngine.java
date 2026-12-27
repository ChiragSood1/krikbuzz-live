package in.krikbuzz.match;

import java.util.ArrayList;
import java.util.List;

import static in.krikbuzz.match.Outcome.Kind;
import static in.krikbuzz.match.Scorecard.*;

/** Pure scoring transitions. No clock, persistence, scheduling or random selection. */
public final class CricketEngine {
    private CricketEngine() {}

    private static final Team FALCONS = Team.of("PUN", "Pune Falcons",
            "Nirav Kale", "Kunal Batra", "Danish Roy", "Aditya Nair", "Dev Gill", "Rishi More",
            "Manav Rao", "Sameer Anand", "Sahil Prasad", "Rohan Sen", "Yash Pawar");
    private static final Team COMETS = Team.of("JAI", "Jaipur Comets",
            "Arjun Joshi", "Kabir Jain", "Ishan Verma", "Nikhil Singh", "Harsh Desai", "Rajat Das",
            "Aman Mishra", "Varun Kapoor", "Ajay Patel", "Vihaan Mehta", "Nitin Gupta");

    public static Scorecard demo() {
        return start(1, 5, FALCONS, COMETS);
    }

    static Scorecard start(long gameId, int overs, Team first, Team second) {
        if (overs < 1 || overs > 20) throw new IllegalArgumentException("Invalid innings length");
        return new Scorecard(gameId, overs, first, second, List.of(open(first, second, overs, null)), null);
    }

    private static Innings open(Team bat, Team field, int overs, Integer target) {
        var batters = bat.players().stream().limit(11).map(p -> new Batter(p.id(), 0, 0, 0, 0, null, null)).toList();
        var attack = WankhedeReplay.recorded(bat.id()) ? WankhedeReplay.bowlers(bat.id(), field)
                : field.players().subList(6, 11);
        var bowlers = attack.stream().map(p -> new Bowler(p.id(), 0, 0, 0, 0, 0, 0, 0)).toList();
        var opening = new Partnership(batters.getFirst().playerId(), batters.get(1).playerId(), 0, 0);
        return new Innings(bat.id(), field.id(), Score.of(0, 0, 0, overs, target), Extras.ZERO,
                batters, bowlers, List.of(opening), 0, 1, 0, 0, false);
    }

    /** Keep the completed result visible until the next real delivery. */
    public static Scorecard ready(Scorecard game) {
        if (game.result() == null) return game;
        return WankhedeReplay.recorded(game.first().id()) ? WankhedeReplay.start(game.gameId() + 1)
                : start(game.gameId() + 1, game.oversPerInnings(), game.second(), game.first());
    }

    public record Play(Scorecard game, Outcome credited, int inningsNumber) {
        public Innings scoredInnings() { return game.innings().get(inningsNumber - 1); }
    }

    public static Play play(Scorecard previous, Outcome selected) {
        Scorecard game = ready(previous);
        Innings before = game.current();
        if (before.freeHit() && selected.wicket()) {
            throw new IllegalArgumentException("Bowler dismissal on a free hit");
        }
        Integer needed = before.score().runsNeeded();
        Outcome ball = needed == null ? selected : selected.stopAtTarget(needed);
        Innings after = apply(before, ball, game.oversPerInnings());
        var innings = new ArrayList<>(game.innings());
        int number = innings.size();
        innings.set(number - 1, after);
        Result result = null;
        if (after.score().complete()) {
            if (number == 1) {
                innings.add(open(game.second(), game.first(), game.oversPerInnings(), after.score().runs() + 1));
            } else {
                result = finish(after);
            }
        }
        var updated = new Scorecard(game.gameId(), game.oversPerInnings(), game.first(), game.second(), innings, result);
        return new Play(updated, ball, number);
    }

    private static Result finish(Innings chase) {
        Score score = chase.score();
        int deficit = score.target() - 1 - score.runs();
        if (deficit > 0) return new Result(Finish.RUNS, chase.bowlingTeam(), deficit);
        if (deficit == 0) return new Result(Finish.TIE, null, 0);
        return new Result(Finish.WICKETS, chase.battingTeam(), 10 - score.wickets());
    }

    private static Innings apply(Innings before, Outcome ball, int overs) {
        Score old = before.score();
        Score score = Score.of(old.runs() + ball.total(), old.wickets() + (ball.wicket() ? 1 : 0),
                old.legalBalls() + (ball.legal() ? 1 : 0), overs, old.target());
        boolean endOver = ball.legal() && score.legalBalls() % 6 == 0;
        int charge = before.overCharge() + ball.chargedToBowler();

        int striker = before.strikerIndex();
        int partner = before.nonStrikerIndex();
        var batting = new ArrayList<>(before.batting());
        var bowling = new ArrayList<>(before.bowling());
        var stands = new ArrayList<>(before.partnerships());
        batting.set(striker, before.striker().face(ball, before.bowler().playerId()));
        bowling.set(before.bowlerIndex(), before.bowler().bowl(ball, charge));
        stands.set(stands.size() - 1, stands.getLast().add(ball));

        if (!score.complete()) {
            if (ball.wicket()) {
                striker = score.wickets() + 1;
                stands.add(new Partnership(batting.get(striker).playerId(), batting.get(partner).playerId(), 0, 0));
            }
            // Running and a change of ends are independent. Two swaps cancel out.
            if ((ball.runs() % 2 == 1) != endOver) {
                int swap = striker;
                striker = partner;
                partner = swap;
            }
        }
        boolean freeHit = !score.complete() && (ball.kind() == Kind.NO_BALL || (before.freeHit() && !ball.legal()));
        return new Innings(before.battingTeam(), before.bowlingTeam(), score, before.extras().add(ball),
                batting, bowling, stands, striker, partner, endOver ? 0 : before.attemptsInOver() + 1,
                endOver ? 0 : charge, freeHit);
    }
}
