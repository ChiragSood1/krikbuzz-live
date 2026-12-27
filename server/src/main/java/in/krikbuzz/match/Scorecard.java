package in.krikbuzz.match;

import java.util.List;
import java.util.stream.IntStream;

import com.fasterxml.jackson.annotation.JsonProperty;

import in.krikbuzz.match.Outcome.Kind;

/** A bounded, immutable snapshot of one game. Sequence numbers belong to the stream. */
public record Scorecard(long gameId, int oversPerInnings, Team first, Team second,
                        List<Innings> innings, Result result) {
    public Scorecard {
        innings = List.copyOf(innings);
    }

    public record Player(String id, String name) {}

    public record Team(String id, String name, List<Player> players) {
        public Team {
            players = List.copyOf(players);
            if (players.size() != 11 && players.size() != 12) throw new IllegalArgumentException("Expected an XI with optional impact player");
        }

        static Team of(String code, String name, String... names) {
            return new Team(code, name, IntStream.range(0, names.length)
                    .mapToObj(i -> new Player(code + "-" + (i + 1), names[i])).toList());
        }
    }

    public record Extras(int wides, int noBalls, int byes, int legByes) {
        static final Extras ZERO = new Extras(0, 0, 0, 0);

        Extras add(Outcome ball) {
            return switch (ball.kind()) {
                case WIDE -> new Extras(wides + ball.total(), noBalls, byes, legByes);
                case NO_BALL -> new Extras(wides, noBalls + 1, byes, legByes);
                case BYE -> new Extras(wides, noBalls, byes + ball.runs(), legByes);
                case LEG_BYE -> new Extras(wides, noBalls, byes, legByes + ball.runs());
                default -> this;
            };
        }
    }

    public record Batter(String playerId, int runs, int ballsFaced, int fours, int sixes,
                         Kind dismissedBy, String bowlerId) {
        @JsonProperty(access = JsonProperty.Access.READ_ONLY)
        public Double strikeRate() {
            return ballsFaced == 0 ? null : Math.round(10000.0 * runs / ballsFaced) / 100.0;
        }

        Batter face(Outcome ball, String bowler) {
            if (ball.kind() == Kind.WIDE) return this;
            return new Batter(playerId, runs + ball.batRuns(), ballsFaced + 1,
                    fours + (ball.batRuns() == 4 ? 1 : 0), sixes + (ball.batRuns() == 6 ? 1 : 0),
                    ball.wicket() ? ball.kind() : null, ball.wicket() ? bowler : null);
        }
    }

    public record Bowler(String playerId, int legalBalls, int runs, int wickets,
                         int wides, int noBalls, int dots, int maidens) {
        @JsonProperty(access = JsonProperty.Access.READ_ONLY)
        public Double economy() {
            return legalBalls == 0 ? null : Score.rate(runs, legalBalls);
        }

        Bowler bowl(Outcome ball, int overCharge) {
            return new Bowler(playerId, legalBalls + (ball.legal() ? 1 : 0),
                    runs + ball.chargedToBowler(), wickets + (ball.wicket() ? 1 : 0),
                    wides + (ball.kind() == Kind.WIDE ? ball.total() : 0),
                    noBalls + (ball.kind() == Kind.NO_BALL ? 1 : 0),
                    dots + (ball.total() == 0 ? 1 : 0),
                    maidens + (ball.legal() && legalBalls % 6 == 5 && overCharge == 0 ? 1 : 0));
        }
    }

    public record Partnership(String batterA, String batterB, int runs, int legalBalls) {
        Partnership add(Outcome ball) {
            return new Partnership(batterA, batterB, runs + ball.total(), legalBalls + (ball.legal() ? 1 : 0));
        }
    }

    public record Score(int runs, int wickets, int legalBalls, String overs, double runRate,
                        Integer target, Integer runsNeeded, int ballsRemaining, Double requiredRunRate) {
        static Score of(int runs, int wickets, int legalBalls, int limit, Integer target) {
            int left = limit * 6 - legalBalls;
            Integer needed = target == null ? null : Math.max(0, target - runs);
            boolean liveChase = needed != null && needed > 0 && left > 0 && wickets < 10;
            return new Score(runs, wickets, legalBalls, legalBalls / 6 + "." + legalBalls % 6,
                    legalBalls == 0 ? 0 : rate(runs, legalBalls), target, needed, left,
                    liveChase ? rate(needed, left) : null);
        }

        private static double rate(int runs, int balls) {
            return Math.round(runs * 600.0 / balls) / 100.0;
        }

        public boolean complete() {
            return wickets == 10 || ballsRemaining == 0 || (target != null && runs >= target);
        }
    }

    public record Innings(String battingTeam, String bowlingTeam, Score score, Extras extras,
                          List<Batter> batting, List<Bowler> bowling, List<Partnership> partnerships,
                          int strikerIndex, int nonStrikerIndex, int attemptsInOver, int overCharge,
                          boolean freeHit) {
        public Innings {
            batting = List.copyOf(batting);
            bowling = List.copyOf(bowling);
            partnerships = List.copyOf(partnerships);
        }

        public int over() { return score.legalBalls() / 6 + 1; }
        public Batter striker() { return batting.get(strikerIndex); }
        public Batter nonStriker() { return batting.get(nonStrikerIndex); }
        public int bowlerIndex() {
            return WankhedeReplay.recorded(battingTeam) ? WankhedeReplay.bowlerIndex(this)
                    : (over() - 1) % bowling.size();
        }
        public Bowler bowler() { return bowling.get(bowlerIndex()); }
    }

    public enum Finish { RUNS, WICKETS, TIE }
    public record Result(Finish by, String winner, int margin) {}
    public record PredictionTarget(long gameId, int innings, int over) {}

    public Innings current() { return innings.getLast(); }

    public PredictionTarget nextPrediction() {
        if (result != null) return new PredictionTarget(gameId + 1, 1, 1);
        int next = current().over() + (current().attemptsInOver() == 0 ? 0 : 1);
        if (next <= oversPerInnings) return new PredictionTarget(gameId, innings.size(), next);
        return innings.size() == 1 ? new PredictionTarget(gameId, 2, 1) : null;
    }
}
