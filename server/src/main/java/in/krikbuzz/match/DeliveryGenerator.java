package in.krikbuzz.match;

import java.util.random.RandomGenerator;

import static in.krikbuzz.match.Outcome.Kind.*;

/** Heuristic five-over cricket. No external scores or player performance data. */
final class DeliveryGenerator {
    private DeliveryGenerator() {}

    static Outcome select(Scorecard game, RandomGenerator random) {
        var innings = game.current();
        var score = innings.score();
        boolean attacking = score.ballsRemaining() <= 6
                || (score.requiredRunRate() != null && score.requiredRunRate() >= 11);
        boolean tail = innings.strikerIndex() >= 7;
        int pick = random.nextInt(1000);
        if (pick < 34) return new Outcome(WIDE, random.nextInt(12) == 0 ? 1 : 0);
        if (pick < 49) return new Outcome(NO_BALL, random.nextBoolean() ? 0 : random.nextInt(1, 3));
        if (pick < 66) return new Outcome(random.nextBoolean() ? BYE : LEG_BYE, 1);

        int wicketChance = 44 + (attacking ? 25 : 0) + (tail ? 25 : 0);
        if (!innings.freeHit() && pick < 66 + wicketChance) {
            return new Outcome(switch (random.nextInt(5)) {
                case 0 -> BOWLED;
                case 1 -> LBW;
                default -> CAUGHT;
            }, 0);
        }

        int intent = (attacking ? 45 : 0) + (innings.freeHit() ? 85 : 0) - (tail ? 35 : 0);
        if (pick >= 940 - intent) return new Outcome(BAT, 6);
        if (pick >= 810 - 2 * intent) return new Outcome(BAT, 4);
        if (pick >= 800 - 2 * intent) return new Outcome(BAT, 3);
        if (pick >= 700 - 2 * intent) return new Outcome(BAT, 2);
        if (pick >= 390 - intent) return new Outcome(BAT, 1);
        return new Outcome(BAT, 0);
    }
}
