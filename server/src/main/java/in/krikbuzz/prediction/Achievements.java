package in.krikbuzz.prediction;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
class Achievements {
    record Badge(String code,int progress,int goal,Instant unlockedAt) {}
    private final JdbcClient db;

    Achievements(JdbcClient db) { this.db=db; }

    @PostMapping("/api/matches/{id}/achievements")
    @Transactional
    public List<Badge> sync(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return evaluate(id,UUID.fromString(jwt.getSubject()));
    }

    // Lazy reconciliation keeps lifetime aggregates off the simulator transaction.
    List<Badge> evaluate(String id, UUID fan) {
        var stats=db.sql("""
                WITH ordered AS (
                  SELECT *,count(*) FILTER(WHERE points<10) OVER(ORDER BY game_id,innings,over_no) AS misses
                  FROM krikbuzz.predictions WHERE match_id=? AND user_id=?
                )
                SELECT count(*) AS entries,coalesce(sum(points),0) AS points,
                  count(*) FILTER(WHERE crowd_win) AS wins,
                  count(*) FILTER(WHERE points=10 AND low_votes+mid_votes+high_votes>=5 AND
                    5*(CASE bucket WHEN '0-5' THEN low_votes WHEN '6-10' THEN mid_votes ELSE high_votes END)
                    < low_votes+mid_votes+high_votes) AS odds,
                  coalesce((SELECT max(n) FROM (
                    SELECT count(*) AS n FROM ordered WHERE points=10 GROUP BY game_id,misses
                  ) streaks),0) AS best
                FROM ordered
                """).params(id,fan).query((r,i)->new int[]{r.getInt("entries"),r.getInt("points"),
                        r.getInt("wins"),r.getInt("odds"),r.getInt("best")}).single();
        int titles=db.sql("""
                WITH standings AS (
                  SELECT game_id,user_id,count(*) OVER(PARTITION BY game_id) AS fans,
                    row_number() OVER(PARTITION BY game_id ORDER BY sum(points) DESC,
                      count(*) FILTER(WHERE points=10) DESC,min(created_at),user_id) AS place
                  FROM krikbuzz.predictions JOIN krikbuzz.games USING(match_id,game_id)
                  WHERE match_id=? AND card->>'result' IS NOT NULL AND game_id IN (
                    SELECT game_id FROM krikbuzz.predictions WHERE match_id=? AND user_id=?)
                  GROUP BY game_id,user_id HAVING count(points)>0
                ) SELECT count(*) FROM standings WHERE place=1 AND fans>=5 AND user_id=?
                """).params(id,id,fan,fan).query(Integer.class).single();
        var result=new ArrayList<Badge>();
        int[] values={stats[0],stats[4],stats[4],stats[3],titles,stats[1],stats[2]};
        int[] goals={1,3,5,1,1,100,3};
        String[] names={"First innings","Sharp shooter","Cricket oracle","Against the odds",
                        "Match king","Centurion","Crowd breaker"};
        for (int i=0;i<names.length;i++) {
            if (values[i]>=goals[i]) db.sql("""
                    INSERT INTO krikbuzz.achievements(match_id,user_id,code) VALUES (?,?,?) ON CONFLICT DO NOTHING
                    """).params(id,fan,names[i]).update();
        }
        Map<String,Instant> earned=new HashMap<>();
        db.sql("SELECT code,unlocked_at FROM krikbuzz.achievements WHERE match_id=? AND user_id=?")
                .params(id,fan).query(r->{ earned.put(r.getString(1),r.getTimestamp(2).toInstant()); });
        for (int i=0;i<names.length;i++) result.add(new Badge(names[i],values[i],goals[i],earned.get(names[i])));
        return result;
    }
}
