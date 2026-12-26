package in.krikbuzz.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    record Signup(@NotBlank @Email @Size(max = 254) String email,
                  @NotBlank @Size(min = 8, max = 128) String password,
                  @NotBlank @Size(max = 60) @Pattern(regexp = "[^\\p{Cc}]+") String name) {
        Signup {
            email = AuthService.normalize(email);
            name = name == null ? "" : name.strip();
        }

        @Override public String toString() { return "Signup[redacted]"; }
    }

    record Login(@NotBlank @Email @Size(max = 254) String email,
                 @NotBlank @Size(max = 128) String password) {
        Login {
            email = AuthService.normalize(email);
        }

        @Override public String toString() { return "Login[redacted]"; }
    }

    private final AuthService auth;

    private final AttemptWindow attempts;
    private final BrowserSession sessions;

    AuthController(AuthService auth, AttemptWindow attempts, BrowserSession sessions) {
        this.attempts = attempts;
        this.sessions = sessions;
        this.auth = auth;
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    AuthService.Session signup(@Valid @RequestBody Signup request, HttpServletRequest http, HttpServletResponse response) {
        attempts.check("auth:" + http.getRemoteAddr(), 60);
        attempts.check("account:" + request.email(), 10);
        var result = auth.signup(request.email(), request.name(), request.password());
        if ("remember".equals(http.getHeader("X-Krikbuzz")))
            sessions.remember(response, "fan".equals(result.user().role()) ? result.token() : "");
        return result;
    }

    @PostMapping("/login")
    AuthService.Session login(@Valid @RequestBody Login request, HttpServletRequest http, HttpServletResponse response) {
        attempts.check("auth:" + http.getRemoteAddr(), 60);
        attempts.check("account:" + request.email(), 10);
        var result = auth.login(request.email(), request.password());
        if ("remember".equals(http.getHeader("X-Krikbuzz")))
            sessions.remember(response, "fan".equals(result.user().role()) ? result.token() : "");
        return result;
    }

    // Do not echo rejected credential values in errors or validation logs.
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void invalidRequest() {}
}
