package in.krikbuzz.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import in.krikbuzz.auth.UserRepository.User;

@Service
class AuthService {
    record Session(String token, User user) {
        @Override
        public String toString() {
            return "Session[redacted]";
        }
    }

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final String dummyHash;
    private final DemoAdmin admin;

    AuthService(UserRepository users, PasswordEncoder passwords, JwtEncoder tokens, DemoAdmin admin) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
        this.admin = admin;
    }

    static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    Session signup(String email, String name, String password) {
        User fan = users.createFan(email, name, passwords.encode(password))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        return issue(fan);
    }

    Session login(String email, String password) {
        var account = users.find(email);
        // Do comparable password work even for unregistered addresses.
        String hash = account.map(UserRepository.Credentials::hash).orElse(dummyHash);
        if (!passwords.matches(password, hash) || account.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        User user = account.get().user();
        if (user.role().equals("admin") && !admin.isActive(user.id().toString())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return issue(user);
    }

    private Session issue(User user) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer(SecurityConfig.ISSUER)
                .subject(user.id().toString())
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofHours(1)))
                .claim("role", user.role())
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = tokens.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new Session(token, user);
    }
}
