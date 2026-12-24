package in.krikbuzz.match;

import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static in.krikbuzz.match.CricketEngine.*;
import static in.krikbuzz.match.Outcome.Kind.*;
import static in.krikbuzz.match.Scorecard.*;
import static org.assertj.core.api.Assertions.*;

class CricketEngineTest {
    private static final Outcome DOT = new Outcome(BAT, 0);
    private static final Outcome WICKET = new Outcome(BOWLED, 0);
    private static final Outcome WIDE_ONE = new Outcome(WIDE, 0);

    private Scorecard repeat(Scorecard state, int count, Outcome outcome) {
        for (int i = 0; i < count; i++) state = play(state, outcome).game();
        return state;
    }

    private Scorecard chase(int firstScore) {
        var game = start(1, 1, demo().first(), demo().second());
        game = play(game, new Outcome(BAT, firstScore)).game();
        return repeat(game, 5, DOT);
    }

    @Test
    void oversAreBaseSixAndWidesDoNotConsumeTheSixthBall() {
        var game = repeat(start(1, 20, demo().first(), demo().second()), 89, DOT);
        assertThat(game.current().score().overs()).isEqualTo("14.5");
        assertThat(game.current().score().legalBalls()).isEqualTo(89);
        var wide = play(game, WIDE_ONE).game();
        assertThat(wide.current().score().overs()).isEqualTo("14.5");
        var end = play(wide, DOT).game();
        assertThat(end.current().score().overs()).isEqualTo("15.0");
        assertThat(end.current().score().runRate()).isEqualTo(0.07);
    }

    @Test
    void illegalOpeningBallLocksOverWithoutInflatingTheRate() {
        var game = demo();
        assertThat(game.nextPrediction()).isEqualTo(new PredictionTarget(1, 1, 1));
        var wide = play(game, new Outcome(WIDE, 1)).game();
        assertThat(wide.current().score().runRate()).isZero();
        assertThat(wide.current().score().runs()).isEqualTo(2);
        assertThat(wide.current().strikerIndex()).isEqualTo(1);
        assertThat(wide.current().bowler().economy()).isNull();
        assertThat(wide.current().nonStriker().ballsFaced()).isZero();
        assertThat(wide.nextPrediction()).isEqualTo(new PredictionTarget(1, 1, 2));
        var end = repeat(wide, 6, DOT);
        assertThat(end.nextPrediction()).isEqualTo(wide.nextPrediction());
        assertThat(end.current().bowling().getFirst().maidens()).isZero();
        assertThat(end.current().bowlerIndex()).isOne();
    }

    @Test
    void penaltyNeverChangesEndsAndAFreeHitSurvivesWidesAndNoBalls() {
        var game = play(demo(), new Outcome(NO_BALL, 1)).game();
        var first = game.current();
        assertThat(first.score().runs()).isEqualTo(2);
        assertThat(first.strikerIndex()).isOne();
        assertThat(first.nonStriker().runs()).isOne();
        assertThat(first.nonStriker().ballsFaced()).isOne();
        assertThat(first.freeHit()).isTrue();
        var wide = play(game, WIDE_ONE).game();
        var again = play(wide, new Outcome(NO_BALL, 4)).game();
        assertThat(again.current().striker().fours()).isOne();
        assertThat(again.current().freeHit()).isTrue();
        assertThatThrownBy(() -> play(again, WICKET)).isInstanceOf(IllegalArgumentException.class);
        var legal = play(again, new Outcome(BAT, 6)).game().current();
        assertThat(legal.freeHit()).isFalse();
        assertThat(legal.score().runs()).isEqualTo(14);
        assertThat(legal.score().legalBalls()).isOne();
        assertThat(legal.extras()).isEqualTo(new Extras(1, 2, 0, 0));
        assertThat(legal.striker().sixes()).isOne();
        assertThat(legal.striker().strikeRate()).isEqualTo(500);
        assertThat(legal.bowler().runs()).isEqualTo(14);
        assertThat(legal.bowler().economy()).isEqualTo(84);
        assertThat(legal.partnerships().getFirst().runs()).isEqualTo(14);
    }

    @Test
    void byesAndLegByesChangeTheTeamScoreButPreserveAMaiden() {
        var game = play(demo(), new Outcome(BYE, 1)).game();
        assertThat(game.current().strikerIndex()).isOne();
        game = play(game, new Outcome(LEG_BYE, 2)).game();
        var innings = repeat(game, 4, DOT).current();
        assertThat(innings.extras()).isEqualTo(new Extras(0, 0, 1, 2));
        assertThat(innings.score().runs()).isEqualTo(3);
        assertThat(innings.bowling().getFirst().runs()).isZero();
        assertThat(innings.bowling().getFirst().maidens()).isOne();
        assertThat(innings.batting().stream().mapToInt(Batter::runs).sum()).isZero();
    }

    @Test
    void oddRunOnBallSixCancelsTheChangeOfEnds() {
        var game = repeat(demo(), 5, DOT);
        assertThat(play(game, new Outcome(BAT, 3)).game().current().strikerIndex()).isZero();
        assertThat(play(game, new Outcome(BAT, 2)).game().current().strikerIndex()).isOne();
        assertThat(game.current().score().legalBalls()).isEqualTo(5);
    }

    @ParameterizedTest
    @EnumSource(value = Outcome.Kind.class, names = {"BOWLED", "CAUGHT", "LBW"})
    void wicketOnLastBallBringsNewBatterToNonStrikersEnd(Outcome.Kind kind) {
        var game = repeat(demo(), 5, DOT);
        var innings = play(game, new Outcome(kind, 0)).game().current();
        assertThat(innings.strikerIndex()).isOne();
        assertThat(innings.nonStrikerIndex()).isEqualTo(2);
        assertThat(innings.batting().getFirst().dismissedBy()).isEqualTo(kind);
        assertThat(innings.batting().getFirst().bowlerId()).isEqualTo(game.current().bowler().playerId());
        assertThat(innings.bowling().getFirst().wickets()).isOne();
        assertThat(innings.partnerships()).hasSize(2);
        assertThat(innings.partnerships().getFirst().legalBalls()).isEqualTo(6);
        assertThat(innings.partnerships().getLast().legalBalls()).isZero();
    }

    @Test
    void allOutTransitionsImmediatelyAndTheNextGameReversesTheOrder() {
        var chase = repeat(demo(), 10, WICKET);
        assertThat(chase.innings()).hasSize(2);
        assertThat(chase.innings().getFirst().score().wickets()).isEqualTo(10);
        assertThat(chase.innings().getFirst().partnerships()).hasSize(10);
        assertThat(chase.current().score().target()).isOne();
        assertThat(chase.current().score().requiredRunRate()).isEqualTo(0.2);
        assertThat(chase.nextPrediction()).isEqualTo(new PredictionTarget(1, 2, 1));
        var win = play(chase, WIDE_ONE).game();
        assertThat(win.result()).isEqualTo(new Result(Finish.WICKETS, win.second().id(), 10));
        assertThat(win.current().score().legalBalls()).isZero();
        assertThat(win.current().score().requiredRunRate()).isNull();
        assertThat(win.nextPrediction()).isEqualTo(new PredictionTarget(2, 1, 1));
        var next = play(win, DOT).game();
        assertThat(next.gameId()).isEqualTo(2);
        assertThat(next.first()).isEqualTo(win.second());
        assertThat(next.current().score().legalBalls()).isOne();
        assertThat(next.current().score().target()).isNull();
    }

    @Test
    void winningPenaltyPrecedesAnyBatRunsAndBoundariesAreOtherwiseCreditedInFull() {
        var penalty = play(chase(0), new Outcome(NO_BALL, 6));
        assertThat(penalty.credited().batRuns()).isZero();
        assertThat(penalty.scoredInnings().score().runs()).isOne();
        var boundary = play(chase(1), new Outcome(BAT, 6));
        assertThat(boundary.scoredInnings().score().runs()).isEqualTo(6);
        var running = play(chase(1), new Outcome(BAT, 3));
        assertThat(running.credited().batRuns()).isEqualTo(2);
    }

    @Test
    void finalLegalBallCanTieOrWinAndOnlyTheChaseHasARequiredRate() {
        var game = chase(4);
        assertThat(game.innings().getFirst().score().requiredRunRate()).isNull();
        assertThat(game.current().score().target()).isEqualTo(5);
        game = play(game, new Outcome(BAT, 4)).game();
        assertThat(game.current().score().requiredRunRate()).isEqualTo(1.2);
        assertThat(game.nextPrediction()).isNull();
        game = repeat(game, 4, DOT);
        assertThat(game.current().score().requiredRunRate()).isEqualTo(6);
        assertThat(play(game, DOT).game().result()).isEqualTo(new Result(Finish.TIE, null, 0));
        assertThat(play(game, new Outcome(BAT, 1)).game().result().by()).isEqualTo(Finish.WICKETS);
        var defence = repeat(chase(4), 6, DOT);
        assertThat(defence.result()).isEqualTo(new Result(Finish.RUNS, defence.first().id(), 4));
    }

    @Test
    void seededGamesConserveRunsBallsWicketsAndPartnerships() {
        var random = new Random(2026);
        var game = demo();
        for (int i = 0; i < 10_000; i++) {
            var ball = DeliveryGenerator.select(ready(game), random);
            var transition = play(game, ball);
            game = transition.game();
            Innings in = transition.scoredInnings();
            Extras x = in.extras();
            int bat = in.batting().stream().mapToInt(Batter::runs).sum();
            int conceded = in.bowling().stream().mapToInt(Bowler::runs).sum();
            assertThat(bat + x.wides() + x.noBalls() + x.byes() + x.legByes()).isEqualTo(in.score().runs());
            assertThat(conceded + x.byes() + x.legByes()).isEqualTo(in.score().runs());
            assertThat(in.bowling().stream().mapToInt(Bowler::legalBalls).sum()).isEqualTo(in.score().legalBalls());
            assertThat(in.bowling().stream().mapToInt(Bowler::wickets).sum()).isEqualTo(in.score().wickets());
            assertThat(in.partnerships().stream().mapToInt(Partnership::runs).sum()).isEqualTo(in.score().runs());
            assertThat(in.partnerships().stream().mapToInt(Partnership::legalBalls).sum()).isEqualTo(in.score().legalBalls());
            if (!in.score().complete()) {
                assertThat(in.striker().dismissedBy()).isNull();
                assertThat(in.nonStriker().dismissedBy()).isNull();
                assertThat(in.strikerIndex()).isNotEqualTo(in.nonStrikerIndex());
            }
        }
        assertThat(game.gameId()).isGreaterThan(100);
    }
}
