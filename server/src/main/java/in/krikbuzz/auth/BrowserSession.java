package in.krikbuzz.auth;

import java.util.UUID;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class BrowserSession {
    private final JwtDecoder decoder;
    private final JdbcClient db;
    private final boolean secure;

    BrowserSession(JwtDecoder decoder, JdbcClient db, @Value("${SESSION_SECURE:false}") boolean secure) {
        this.decoder = decoder;
        this.db = db;
        this.secure = secure;
    }

    void remember(HttpServletResponse response, String token) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from("kb_session", token)
                .path("/api/auth/session").httpOnly(true).secure(secure).sameSite("Strict")
                .maxAge(token.isEmpty() ? 0 : 3600).build().toString());
    }

    @PostMapping(value="/session", headers="X-Krikbuzz=restore")
    AuthService.Session restore(@CookieValue(name="kb_session",defaultValue="") String token) {
        if (!token.isEmpty()) {
            try {
                var jwt = decoder.decode(token);
                var id = UUID.fromString(jwt.getSubject());
                var user = db.sql("SELECT email,name,role FROM krikbuzz.users WHERE id=? AND role='fan'")
                        .param(id).query((r,i) -> new UserRepository.User(id,r.getString(1),r.getString(2),r.getString(3)))
                        .optional();
                if (user.isPresent() && "fan".equals(jwt.getClaimAsString("role")))
                    return new AuthService.Session(token,user.get());
            } catch (JwtException | IllegalArgumentException ignored) {
                // An invalid cookie never creates a new token.
            }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    @PostMapping(value="/session", headers="X-Krikbuzz=logout")
    void logout(HttpServletResponse response) { remember(response,""); }
}
