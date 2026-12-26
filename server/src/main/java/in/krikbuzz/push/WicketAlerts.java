package in.krikbuzz.push;

import in.krikbuzz.auth.AttemptWindow;
import in.krikbuzz.match.Delivery;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/matches/demo/alerts")
class WicketAlerts {
    record Subscription(String endpoint,String key,String auth,boolean remove) {
        @Override public String toString() { return "Subscription[redacted]"; }
    }

    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final WebPush push;
    private final String publicKey;
    private final JdbcClient db;
    private final AttemptWindow limits;
    private final JsonMapper json;

    WicketAlerts(JdbcClient db, AttemptWindow limits, JsonMapper json,
                 @Value("${VAPID_PUBLIC_KEY:}") String pub, @Value("${VAPID_PRIVATE_KEY:}") String secret,
                 @Value("${VAPID_SUBJECT:}") String subject) {
        this.db=db;
        this.limits=limits;
        this.json=json;
        WebPush configured=null;
        if (!pub.isBlank() && !secret.isBlank() && subject.startsWith("mailto:")) {
            try { configured=new WebPush(pub,secret,subject); }
            catch (Exception invalid) { org.slf4j.LoggerFactory.getLogger(getClass()).warn("Invalid push configuration"); }
        }
        push=configured;
        publicKey=push==null?"":pub;
    }

    @GetMapping
    Map<String,String> configuration() { return Map.of("publicKey",publicKey); }

    @PostMapping
    Map<String,Boolean> update(@AuthenticationPrincipal Jwt jwt,@RequestBody Subscription s) {
        limits.check("push:"+jwt.getSubject(),10);
        var user=UUID.fromString(jwt.getSubject());
        if (!WebPush.allowed(s.endpoint)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (s.remove) {
            db.sql("DELETE FROM krikbuzz.push_subscriptions WHERE endpoint=? AND user_id=?")
                    .params(s.endpoint,user).update();
        } else {
            if (push==null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            if (s.auth==null || s.key==null || !s.auth.matches("[A-Za-z0-9_-]{22}") ||
                    !s.key.matches("[A-Za-z0-9_-]{87}")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            db.sql("""
                    INSERT INTO krikbuzz.push_subscriptions(endpoint,user_id,p256dh,auth,last_seq)
                    SELECT ?,?,?,?,seq FROM krikbuzz.match_streams WHERE id='demo'
                    ON CONFLICT(endpoint) DO UPDATE SET user_id=excluded.user_id,p256dh=excluded.p256dh,auth=excluded.auth
                    """).params(s.endpoint,user,s.key,s.auth).update();
        }
        return Map.of("enabled",!s.remove);
    }

    @TransactionalEventListener
    void wicket(Delivery d) {
        if (push!=null && d.matchId().equals("demo") && d.wicketType()!=null)
            worker.execute(()->notifyFans(d));
    }

    private void notifyFans(Delivery d) {
        try {
            var rows=db.sql("""
                    UPDATE krikbuzz.push_subscriptions SET last_seq=? WHERE last_seq<?
                    RETURNING endpoint,p256dh,auth
                    """).params(d.seq(),d.seq()).query((r,i)->new Subscription(r.getString(1),r.getString(2),r.getString(3),false)).list();
            var payload=json.writeValueAsBytes(Map.of("title","Wicket! "+d.battingTeam()+" "+d.score().runs()+"/"+d.score().wickets(),
                    "body",d.wicketType()+" · Tap for the delivery","seq",d.seq(),"game",d.gameId(),"innings",d.innings(),"over",d.over()));
            for (var row:rows) {
                if (d.createdAt().plusSeconds(60).isBefore(java.time.Instant.now())) break;
                try {
                    int status=push.send(row.endpoint,row.key,row.auth,payload);
                    if (status==404 || status==410)
                        db.sql("DELETE FROM krikbuzz.push_subscriptions WHERE endpoint=? AND last_seq=?")
                                .params(row.endpoint,d.seq()).update();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception unavailable) {
                    // Never log the subscription URL or block another fan on a retry.
                }
            }
        } catch (RuntimeException unavailable) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("Wicket notification batch unavailable");
        }
    }

    @PreDestroy void stop() { worker.shutdownNow(); }
}
