package vn.phucvuban.staff;

import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class SessionActivity {
    private static final String LAST_ACTION = SessionActivity.class.getName();
    private static final Duration LIMIT = Duration.ofMinutes(30);
    private final Clock clock;

    public SessionActivity(Clock clock) {
        this.clock = clock;
    }

    public void mark(HttpSession session) {
        session.setAttribute(LAST_ACTION, clock.instant());
    }

    public boolean active(HttpSession session) {
        if (session == null) return false;
        try {
            Object lastAction = session.getAttribute(LAST_ACTION);
            return lastAction instanceof Instant instant && clock.instant().isBefore(instant.plus(LIMIT));
        } catch (IllegalStateException expired) {
            return false;
        }
    }
}
