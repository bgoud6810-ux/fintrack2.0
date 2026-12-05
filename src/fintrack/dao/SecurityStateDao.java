package fintrack.dao;

import fintrack.model.SecurityState;
import java.util.Optional;

/**
 * Data Access Object interface for SecurityState entities.
 * Aligned with MySQL fintrack_new.security_state schema.
 */
public interface SecurityStateDao {

    /**
     * Retrieves the security state for the given user ID.
     */
    Optional<SecurityState> findByUserId(String userId);

    /**
     * Atomically records a failed authentication attempt.
     * Increments failed_attempts and, if consecutive failures reach 3, locks the account for 5 minutes.
     */
    void recordFailedAttempt(String userId);

    /**
     * Resets failed attempts to 0, clears lockout, and updates last_successful_auth.
     */
    void resetFailedAttempts(String userId);

    /**
     * Unlocks the user by clearing locked_until and resetting failed_attempts to 0.
     */
    void unlockUser(String userId);

    /**
     * Upserts an explicit SecurityState record.
     */
    void update(SecurityState state);
}

