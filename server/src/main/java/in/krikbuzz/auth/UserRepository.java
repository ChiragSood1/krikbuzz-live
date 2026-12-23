package in.krikbuzz.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class UserRepository {
    record User(UUID id, String email, String name, String role) {}

    record Credentials(User user, String hash) {
        @Override
        public String toString() {
            return "Credentials[redacted]";
        }
    }

    private final JdbcClient db;

    UserRepository(JdbcClient db) {
        this.db = db;
    }

    Optional<User> createFan(String email, String name, String hash) {
        return db.sql("""
                INSERT INTO krikbuzz.users (email, name, password_hash)
                VALUES (?, ?, ?) ON CONFLICT (email) DO NOTHING
                RETURNING id, email, name, role
                """).params(email, name, hash).query(User.class).optional();
    }

    Optional<Credentials> find(String email) {
        return db.sql("""
                SELECT id, email, name, role, password_hash FROM krikbuzz.users WHERE email = ?
                """).param(email).query((row, index) -> new Credentials(
                        new User(row.getObject("id", UUID.class), row.getString("email"),
                                row.getString("name"), row.getString("role")),
                        row.getString("password_hash"))).optional();
    }

    UUID configureAdmin(String email, String hash) {
        return db.sql("""
                INSERT INTO krikbuzz.users AS account (email, name, password_hash, role)
                VALUES (?, 'Demo admin', ?, 'admin')
                ON CONFLICT (email) DO UPDATE SET password_hash = EXCLUDED.password_hash
                WHERE account.role = 'admin'
                RETURNING id
                """).params(email, hash).query(UUID.class).optional()
                .orElseThrow(() -> new IllegalStateException(
                        "Demo admin email belongs to a fan. Choose a dedicated address."));
    }
}
