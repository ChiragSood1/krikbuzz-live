package in.krikbuzz.match;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static in.krikbuzz.match.Scorecard.*;

/** IPL match 21, 7 April 2025. The twelfth roster slot is the additional impact participant. */
final class WankhedeReplay {
    private WankhedeReplay() {}

    private static final Team RCB = Team.of("RCB", "Royal Challengers Bengaluru",
            "Phil Salt", "Virat Kohli", "Devdutt Padikkal", "Rajat Patidar", "Liam Livingstone",
            "Jitesh Sharma", "Tim David", "Krunal Pandya", "Bhuvneshwar Kumar", "Josh Hazlewood",
            "Yash Dayal", "Suyash Sharma");
    private static final Team MI = Team.of("MI", "Mumbai Indians",
            "Rohit Sharma", "Ryan Rickelton", "Will Jacks", "Suryakumar Yadav", "Tilak Varma",
            "Hardik Pandya", "Naman Dhir", "Mitchell Santner", "Deepak Chahar", "Trent Boult",
            "Jasprit Bumrah", "Vignesh Puthur");

    private record Over(String team, int number) {}
    private record Attempt(int number, int striker, int partner, int bowler, Outcome outcome) {}
    private static final Map<Over, List<Attempt>> OVERS = load();

    private static Map<Over, List<Attempt>> load() {
        try (var reader = new BufferedReader(new InputStreamReader(
                WankhedeReplay.class.getResourceAsStream("/1473458.csv"), StandardCharsets.UTF_8))) {
            return reader.lines().skip(1).map(line -> line.split(","))
                    .collect(Collectors.groupingBy(c -> new Over(c[0], Integer.parseInt(c[1])),
                            Collectors.mapping(c -> new Attempt(Integer.parseInt(c[2]), Integer.parseInt(c[3]),
                                    Integer.parseInt(c[4]), Integer.parseInt(c[5]),
                                    new Outcome(Outcome.Kind.valueOf(c[6]), Integer.parseInt(c[7]))), Collectors.toList())));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load IPL replay", e);
        }
    }

    static Scorecard start(long game) {
        return CricketEngine.start(game, 20, RCB, MI);
    }

    static boolean recorded(String team) {
        return team.equals("RCB") || team.equals("MI");
    }

    static List<Player> bowlers(String batting, Team field) {
        return java.util.stream.IntStream.rangeClosed(1, 20)
                .mapToObj(n -> field.players().get(OVERS.get(new Over(batting, n)).getFirst().bowler() - 1))
                .distinct().toList();
    }

    static int bowlerIndex(Innings innings) {
        int slot = OVERS.get(new Over(innings.battingTeam(), Math.min(20, innings.over()))).getFirst().bowler();
        String id = innings.bowlingTeam() + "-" + slot;
        for (int i = 0; i < innings.bowling().size(); i++) {
            if (innings.bowling().get(i).playerId().equals(id)) return i;
        }
        throw new IllegalStateException("Missing replay bowler");
    }

    // Attempt includes wides. The persisted innings alone identifies the next ball after a restart.
    static Outcome next(Scorecard game) {
        var i = game.current();
        var row = OVERS.get(new Over(i.battingTeam(), i.over())).get(i.attemptsInOver());
        if (row.number() != i.attemptsInOver() + 1 || row.striker() != i.strikerIndex() + 1
                || row.partner() != i.nonStrikerIndex() + 1
                || !i.bowler().playerId().equals(i.bowlingTeam() + "-" + row.bowler())) {
            throw new IllegalStateException("Replay diverged at " + i.battingTeam() + " over " + i.over());
        }
        return row.outcome();
    }
}
