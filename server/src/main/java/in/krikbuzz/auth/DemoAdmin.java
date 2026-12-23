package in.krikbuzz.auth;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
class DemoAdmin {
    private record Address(@Email @NotBlank @Size(max = 254) String email) {}

    private final String subject;

    DemoAdmin(UserRepository users, PasswordEncoder passwords, Validator validator,
              @Value("${DEMO_ADMIN_EMAIL:}") String email,
              @Value("${DEMO_ADMIN_PASSWORD:}") String password) {
        String normalized = AuthService.normalize(email);
        if (normalized.isEmpty() && password.isEmpty()) {
            subject = null;
            return;
        }
        if (!validator.validate(new Address(normalized)).isEmpty()
                || password.isBlank() || password.length() < 16 || password.length() > 128) {
            throw new IllegalStateException("Provide a valid demo admin email and a 16–128 character password");
        }
        subject = users.configureAdmin(normalized, passwords.encode(password)).toString();
    }

    boolean isActive(String userId) {
        return subject != null && subject.equals(userId);
    }
}
