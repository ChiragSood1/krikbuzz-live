package in.krikbuzz.prediction;

import java.time.Instant;
import java.util.*;

import in.krikbuzz.match.MatchStore;
import in.krikbuzz.match.Scorecard.PredictionTarget;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Leaderboard {
    public record Pick(long gameId, int innings, int over, String bucket, String status, Integer actualRuns,
                       Integer points, Instant createdAt, long createdSeq, Long resolvedSeq, List<Integer> votes, boolean crowdWin) {}
    public record Row(UUID userId, String name, int rank, int points, int predictions, int settled, int correct,
                      Double accuracy, int streak, int bestStreak, Integer movement) {}
    public record Vote(String bucket, int count, double percentage) {}
    public record Board(long gameId, long version, PredictionTarget nextPrediction, List<Vote> community,
                        List<Row> rankings, int participants, Row personal, List<Pick> history,
                        List<Battle.Side> sides, String supporting, boolean complete) {}

    private final JdbcClient db;
    private final MatchStore store;

    private final Battle battle;

    Leaderboard(JdbcClient db, MatchStore store, Battle battle) {
        this.battle=battle;
        this.db = db;
        this.store = store;
    }

    private record Fan(UUID id, String name, List<Pick> picks) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Board read(String id, UUID viewer) {
        var state = store.snapshot(id);
        long game = state.game().gameId();
        long version = db.sql("SELECT board_version FROM krikbuzz.match_streams WHERE id=?")
                .param(id).query(Long.class).single();
        var fans = new HashMap<UUID, Fan>();
        db.sql("""
                SELECT p.*, u.name FROM krikbuzz.predictions p JOIN krikbuzz.users u ON u.id=p.user_id
                WHERE p.match_id=? AND p.game_id=? ORDER BY p.innings, p.over_no
                """).params(id, game).query(rows -> {
                    UUID user = rows.getObject("user_id", UUID.class);
                    String name = rows.getString("name");
                    fans.computeIfAbsent(user, key -> new Fan(key, name, new ArrayList<>())).picks().add(pick(rows));

                });
        long last = fans.values().stream().flatMap(f -> f.picks().stream()).filter(p -> p.points() != null)
                .mapToLong(Pick::resolvedSeq).max().orElse(0);
        Map<UUID, Integer> previous = new HashMap<>();
        if (last > 0) {
            for (Row r : rank(fans.values(), last, Map.of())) previous.put(r.userId(), r.rank());
        }
        var rows = rank(fans.values(), Long.MAX_VALUE, previous);
        Row me = rows.stream().filter(r -> r.userId().equals(viewer)).findFirst().orElse(null);
        var history = viewer == null ? List.<Pick>of() : db.sql("""
                SELECT * FROM krikbuzz.predictions WHERE match_id=? AND user_id=?
                ORDER BY game_id DESC, innings DESC, over_no DESC LIMIT 12
                """).params(id, viewer).query((rs, i) -> pick(rs)).list();
        return new Board(game, version, state.nextPrediction(), distribution(id, state.nextPrediction()),
                rows.stream().limit(50).toList(), rows.size(), me, history,
                battle.sides(id,game),battle.mine(id,game,viewer),state.game().result()!=null);
    }

    private static Pick pick(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Pick(r.getLong("game_id"), r.getInt("innings"), r.getInt("over_no"),
                r.getString("bucket"), r.getString("status"), r.getObject("actual_runs", Integer.class),
                r.getObject("points", Integer.class), r.getTimestamp("created_at").toInstant(),
                r.getLong("created_seq"), r.getObject("resolved_seq", Long.class),
                List.of(r.getInt("low_votes"),r.getInt("mid_votes"),r.getInt("high_votes")),r.getBoolean("crowd_win"));
    }

    private List<Vote> distribution(String id, PredictionTarget target) {
        if (target == null) return List.of();
        var counts = new HashMap<String, Integer>();
        db.sql("""
                SELECT bucket, count(*) AS votes FROM krikbuzz.predictions
                WHERE match_id=? AND game_id=? AND innings=? AND over_no=? GROUP BY bucket
                """).params(id, target.gameId(), target.innings(), target.over()).query(rs -> {
                    counts.put(rs.getString("bucket"), rs.getInt("votes"));
                });
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        return Scoring.BUCKETS.stream().map(bucket -> {
            int n = counts.getOrDefault(bucket, 0);
            return new Vote(bucket, n, total == 0 ? 0 : percent(n, total));
        }).toList();
    }

    private static double percent(int count, int total) {
        return Math.round(1000.0 * count / total) / 10.0;
    }

    // Exclude later entrants and awards when reconstructing ranks immediately before settlement.
    private static List<Row> rank(Collection<Fan> fans, long before, Map<UUID, Integer> previous) {
        var scores = new ArrayList<Row>();
        var entered = new HashMap<UUID, Instant>();
        for (Fan f : fans) {
            int made = 0, settled = 0, correct = 0, points = 0, streak = 0, best = 0;
            for (Pick p : f.picks()) {
                if (p.createdSeq() >= before) continue;
                made++;
                entered.putIfAbsent(f.id(), p.createdAt());
                if (p.points() == null || p.resolvedSeq() >= before) continue;
                settled++;
                points += p.points();
                if (p.points() == 10) {
                    best = Math.max(best, ++streak);
                    correct++;
                } else streak = 0;
            }
            if (made > 0) scores.add(new Row(f.id(), f.name(), 0, points, made, settled, correct,
                    settled == 0 ? null : percent(correct, settled), streak, best, null));
        }
        scores.sort(Comparator.comparingInt(Row::points).reversed()
                .thenComparing(Comparator.comparingInt(Row::correct).reversed())
                .thenComparing(r -> entered.get(r.userId())).thenComparing(Row::userId));
        var result = new ArrayList<Row>();
        for (var row : scores) {
            int rank = result.size() + 1;
            Integer old = previous.get(row.userId());
            result.add(new Row(row.userId(), row.name(), rank, row.points(), row.predictions(), row.settled(),
                    row.correct(), row.accuracy(), row.streak(), row.bestStreak(), old == null ? null : old - rank));
        }
        return result;
    }
}
