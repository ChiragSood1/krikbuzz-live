package in.krikbuzz.match;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class WankhedeReplayTest {
    @Test
    void scoresEveryRecordedAttemptAcrossRestartsAndLoops() {
        var mapper = new JsonMapper();
        var game = WankhedeReplay.start(1);
        for (int n = 1; n <= 253; n++) {
            game = mapper.readValue(mapper.writeValueAsString(game), Scorecard.class);
            game = CricketEngine.play(game, WankhedeReplay.next(game)).game();
            if (n == 127) {
                assertThat(game.current().score().target()).isEqualTo(222);
                assertThat(game.innings().getFirst().score().wickets()).isEqualTo(5);
                assertThat(game.innings().getFirst().batting().get(1).runs()).isEqualTo(67);
            }
        }
        assertThat(game.current().score().runs()).isEqualTo(209);
        assertThat(game.current().score().wickets()).isEqualTo(9);
        assertThat(game.current().batting().get(4).runs()).isEqualTo(56);
        assertThat(game.current().bowling()).anyMatch(b -> b.playerId().equals("RCB-8") && b.wickets() == 4);
        assertThat(game.result()).isEqualTo(new Scorecard.Result(Scorecard.Finish.RUNS, "RCB", 12));
        assertThat(CricketEngine.ready(game)).isEqualTo(WankhedeReplay.start(2));
    }
}
