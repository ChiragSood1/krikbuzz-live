package in.krikbuzz.prediction;

import in.krikbuzz.match.MatchStore;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Battle {
    record Choice(long gameId,String team) {}
    public record Side(String team,int fans,int settled,int exact,int points) {}
    private final JdbcClient db;
    private final MatchStore store;
    private final PredictionService predictions;

    Battle(JdbcClient db, MatchStore store, PredictionService predictions) {
        this.db=db;
        this.store=store;
        this.predictions=predictions;
    }

    @PostMapping("/api/matches/{id}/support")
    @Transactional
    public Choice support(@PathVariable String id,@AuthenticationPrincipal Jwt jwt,@RequestBody Choice choice) {
        var game=store.lock(id).game();
        if (game.gameId()!=choice.gameId || game.result()!=null)
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (!game.first().id().equals(choice.team) && !game.second().id().equals(choice.team))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        int count=db.sql("INSERT INTO krikbuzz.support VALUES (?,?,?,?) ON CONFLICT DO NOTHING")
                .params(id,choice.gameId,UUID.fromString(jwt.getSubject()),choice.team).update();
        if (count==0) throw new ResponseStatusException(HttpStatus.CONFLICT);
        predictions.changed(id);
        return choice;
    }

    List<Side> sides(String id,long game) {
        return db.sql("""
                SELECT team,count(DISTINCT user_id),count(points),count(*) FILTER(WHERE points=10),coalesce(sum(points),0)
                FROM krikbuzz.support LEFT JOIN krikbuzz.predictions USING(match_id,game_id,user_id)
                WHERE match_id=? AND game_id=? GROUP BY team ORDER BY team
                """).params(id,game).query((r,i)->new Side(r.getString(1),r.getInt(2),r.getInt(3),r.getInt(4),r.getInt(5))).list();
    }

    String mine(String id,long game,UUID user) {
        if (user==null) return null;
        return db.sql("SELECT team FROM krikbuzz.support WHERE match_id=? AND game_id=? AND user_id=?")
                .params(id,game,user).query(String.class).optional().orElse(null);
    }
}
