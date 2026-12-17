package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** Nieudane logowania per para (login, IP), także dla nieistniejących loginów (U-07). */
@Entity
@Table(schema = "core", name = "login_attempt")
public class LoginAttempt {

    @EmbeddedId
    private LoginAttemptId id;

    @Column(name = "failed_count")
    private Integer failedCount;

    @Column(name = "window_start")
    private Instant windowStart;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    /** Dla JPA. */
    protected LoginAttempt() {
    }

    public LoginAttempt(LoginAttemptId id, Instant windowStart) {
        this.id = id;
        this.windowStart = windowStart;
        this.failedCount = 0;
    }

    public LoginAttemptId getId() {
        return id;
    }

    public Integer getFailedCount() {
        return failedCount;
    }

    public Instant getWindowStart() {
        return windowStart;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }
}
