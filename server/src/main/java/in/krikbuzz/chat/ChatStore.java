package in.krikbuzz.chat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class ChatStore {
    public record Message(String matchId, long id, String name, String text, Instant createdAt) {}
    private static final String SELECT = """
            SELECT m.match_id, m.id, u.name, m.message, m.created_at
            FROM krikbuzz.chat_messages m JOIN krikbuzz.users u ON u.id=m.user_id
            """;
    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    ChatStore(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    private Message read(java.sql.ResultSet row, int i) throws java.sql.SQLException {
        return new Message(row.getString(1), row.getLong(2), row.getString(3), row.getString(4),
                row.getTimestamp(5).toInstant());
    }

    public List<Message> history(String match, Long since) {
        if (since == null) {
            return db.sql(SELECT + " WHERE m.match_id=? ORDER BY m.id DESC LIMIT 50")
                    .param(match).query(this::read).list().reversed();
        }
        return db.sql(SELECT + " WHERE m.match_id=? AND m.id>? ORDER BY m.id LIMIT 100")
                .params(match, since).query(this::read).list();
    }

    // Commit the attempt before calling the model. Blocked and failed attempts count, too.
    @Transactional
    public Message reserve(UUID user, UUID request, String match, String text) {
        db.sql("SELECT id FROM krikbuzz.users WHERE id=? FOR UPDATE").param(user)
                .query(UUID.class).optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        var sent = db.sql(SELECT + " WHERE m.user_id=? AND request_id=?")
                .params(user, request).query(this::read).optional();
        if (sent.isPresent()) {
            if (!sent.get().matchId().equals(match) || !sent.get().text().equals(text))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            return sent.get();
        }
        db.sql("DELETE FROM krikbuzz.chat_attempts WHERE user_id=? AND attempted_at <= clock_timestamp() - interval '10 seconds'")
                .param(user).update();
        if (db.sql("SELECT count(*) FROM krikbuzz.chat_attempts WHERE user_id=?")
                .param(user).query(Integer.class).single() >= 5) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        if (db.sql("INSERT INTO krikbuzz.chat_attempts(user_id, request_id) VALUES (?,?) ON CONFLICT DO NOTHING")
                .params(user, request).update() == 0) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return null;
    }

    @Transactional
    public Message approve(UUID user, UUID request, String match, String text) {
        long id = db.sql("""
                INSERT INTO krikbuzz.chat_rooms AS room(match_id,last_id) VALUES (?,1)
                ON CONFLICT(match_id) DO UPDATE SET last_id=room.last_id+1 RETURNING last_id
                """).param(match).query(Long.class).single();
        db.sql("""
                INSERT INTO krikbuzz.chat_messages(match_id,id,user_id,request_id,message)
                VALUES (?,?,?,?,?)
                """).params(match, id, user, request, text).update();
        var message = db.sql(SELECT + " WHERE m.match_id=? AND m.id=?").params(match, id).query(this::read).single();
        events.publishEvent(message);
        return message;
    }
}
