package in.krikbuzz.prediction;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

class ScoringTest {
    @ParameterizedTest
    @CsvSource({"0,10,3,0", "5,10,3,0", "6,3,10,3", "10,3,10,3", "11,0,3,10", "20,0,3,10"})
    void allPicksAtEachBoundary(int total, int low, int middle, int high) {
        assertThat(Scoring.points("0-5", total)).isEqualTo(low);
        assertThat(Scoring.points("6-10", total)).isEqualTo(middle);
        assertThat(Scoring.points("11+", total)).isEqualTo(high);
    }
}
