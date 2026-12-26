package in.krikbuzz.auth;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;

class AttemptWindowTest {
    @Test void capsIndependentWindowsBeforeExpensiveWork() {
        var limiter = new AttemptWindow();
        limiter.check("one",1,0);
        assertThatThrownBy(() -> limiter.check("one",1,1)).isInstanceOf(ResponseStatusException.class);
        limiter.check("two",1,1);
        limiter.check("one",1,60_000_000_000L);
    }
}
