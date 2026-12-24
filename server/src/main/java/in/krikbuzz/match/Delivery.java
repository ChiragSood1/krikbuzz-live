package in.krikbuzz.match;

import java.time.Instant;

import static in.krikbuzz.match.Scorecard.*;

/** The participants are pre-delivery. The score always belongs to the innings that faced the ball. */
public record Delivery(String type, String matchId, long seq, Instant createdAt, long gameId,
                       int innings, int over, int ballInOver, int attemptInOver, String battingTeam,
                       String strikerId, String nonStrikerId, String bowlerId, boolean freeHit,
                       Outcome outcome, boolean legal, int runs, int batRuns, Extras extras,
                       Outcome.Kind wicketType, Score score, boolean inningsComplete, Result result) {
    static Delivery of(String matchId, long seq, Instant time, Innings before, CricketEngine.Play play) {
        Outcome ball = play.credited();
        Score score = play.scoredInnings().score();
        return new Delivery("ball", matchId, seq, time, play.game().gameId(), play.inningsNumber(),
                before.over(), before.score().legalBalls() % 6 + 1, before.attemptsInOver() + 1,
                before.battingTeam(), before.striker().playerId(), before.nonStriker().playerId(),
                before.bowler().playerId(), before.freeHit(), ball, ball.legal(), ball.total(), ball.batRuns(),
                Extras.ZERO.add(ball), ball.wicket() ? ball.kind() : null, score, score.complete(), play.game().result());
    }
}
