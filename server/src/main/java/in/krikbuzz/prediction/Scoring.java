package in.krikbuzz.prediction;

import java.util.List;

/** Bucket order is significant. Extras are part of the over total. */
final class Scoring {
    static final List<String> BUCKETS = List.of("0-5", "6-10", "11+");

    private Scoring() {}

    static int points(String pick, int runs) {
        int predicted = BUCKETS.indexOf(pick);
        if (predicted < 0 || runs < 0) throw new IllegalArgumentException();
        int actual = runs <= 5 ? 0 : runs <= 10 ? 1 : 2;
        return switch (Math.abs(predicted - actual)) {
            case 0 -> 10;
            case 1 -> 3;
            default -> 0;
        };
    }
}
