package in.krikbuzz.prediction;

import java.util.List;
import java.util.UUID;

import in.krikbuzz.match.Delivery;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/matches/{id}")
class BoardController {
    private final Leaderboard board;
    private final JdbcClient db;
    private final JsonMapper json;

    BoardController(Leaderboard board, JdbcClient db, JsonMapper json) {
        this.board = board;
        this.db = db;
        this.json = json;
    }

    @GetMapping("/leaderboard")
    Leaderboard.Board ranks(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return board.read(id, jwt == null ? null : UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/overs/{game}/{innings}/{over}")
    List<Delivery> over(@PathVariable String id, @PathVariable long game, @PathVariable int innings,
                        @PathVariable int over) {
        return db.sql("""
                SELECT payload FROM krikbuzz.deliveries
                WHERE match_id=? AND game_id=? AND innings=? AND over_no=? ORDER BY seq
                """).params(id, game, innings, over)
                .query((r, i) -> json.readValue(r.getString(1), Delivery.class)).list();
    }
}
