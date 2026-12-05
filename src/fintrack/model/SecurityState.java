package fintrack.model;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Represents persistent security and lockout state for a user.
 * Aligned with MySQL fintrack_new.security_state schema.
 */
public class SecurityState {

    private final String userId;                // BIGINT PRIMARY KEY
    private int failedAttempts;                 // INT NOT NULL DEFAULT 0
    private LocalDateTime lockedUntil;          // DATETIME NULL
    private LocalDateTime lastFailedAttempt;    // TIMESTAMP NULL
    private LocalDateTime lastSuccessfulAuth;   // TIMESTAMP NULL
    private LocalDateTime updatedAt;            // TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE

    /**
     * Full constructor aligned with database columns.
     */
    public SecurityState(String userId, int failedAttempts, LocalDateTime lockedUntil,
                         LocalDateTime lastFailedAttempt, LocalDateTime lastSuccessfulAuth,
                         LocalDateTime updatedAt) {
        this.userId = userId;
        this.failedAttempts = failedAttempts;
        this.lockedUntil = lockedUntil;
        this.lastFailedAttempt = lastFailedAttempt;
        this.lastSuccessfulAuth = lastSuccessfulAuth;
        this.updatedAt = updatedAt != null ? updatedAt : LocalDateTime.now();
    }

    /**
     * Initial security state constructor for a new user.
     */
    public SecurityState(String userId) {
        this(userId, 0, null, null, null, LocalDateTime.now());
    }

    public String getUserId() {
        return userId;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public void setFailedAttempts(int failedAttempts) {
        this.failedAttempts = failedAttempts;
    }

    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }

    public void setLockedUntil(LocalDateTime lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

    public LocalDateTime getLastFailedAttempt() {
        return lastFailedAttempt;
    }

    public void setLastFailedAttempt(LocalDateTime lastFailedAttempt) {
        this.lastFailedAttempt = lastFailedAttempt;
    }

    public LocalDateTime getLastSuccessfulAuth() {
        return lastSuccessfulAuth;
    }

    public void setLastSuccessfulAuth(LocalDateTime lastSuccessfulAuth) {
        this.lastSuccessfulAuth = lastSuccessfulAuth;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * Checks if the user is currently locked out.
     */
    public boolean isLocked() {
        return lockedUntil != null && LocalDateTime.now().isBefore(lockedUntil);
    }

    /**
     * Returns remaining lockout seconds; 0 if not locked.
     */
    public long getRemainingLockSeconds() {
        if (!isLocked()) return 0;
        return Math.max(0, Duration.between(LocalDateTime.now(), lockedUntil).getSeconds());
    }

    @Override
    public String toString() {
        return "SecurityState{" +
                "userId='" + userId + '\'' +
                ", failedAttempts=" + failedAttempts +
                ", lockedUntil=" + lockedUntil +
                ", lastFailedAttempt=" + lastFailedAttempt +
                ", lastSuccessfulAuth=" + lastSuccessfulAuth +
                ", updatedAt=" + updatedAt +
                '}';
    }
}

