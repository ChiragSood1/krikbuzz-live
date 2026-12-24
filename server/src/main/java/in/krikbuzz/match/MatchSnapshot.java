package in.krikbuzz.match;

import static in.krikbuzz.match.Scorecard.*;

public record MatchSnapshot(String id, boolean simulated, long seq, Scorecard game, int innings,
                            Score score, String strikerId, String nonStrikerId, String bowlerId,
                            PredictionTarget nextPrediction) {
    static MatchSnapshot of(String id, long seq, Scorecard game) {
        Innings current = game.current();
        boolean finished = game.result() != null;
        return new MatchSnapshot(id, true, seq, game, game.innings().size(), current.score(),
                finished ? null : current.striker().playerId(),
                finished ? null : current.nonStriker().playerId(),
                finished ? null : current.bowler().playerId(), game.nextPrediction());
    }
}
