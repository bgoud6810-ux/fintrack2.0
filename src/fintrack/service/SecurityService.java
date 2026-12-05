package fintrack.service;

import fintrack.dao.UserDao;
import fintrack.model.SecurityToken;
import fintrack.model.User;
import fintrack.util.PasswordSecurityUtil;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Section 15 Centralized Security System.
 * Enforces cryptographic password verification, brute-force lockout,
 * and single-use service-level authorization tokens.
 */
public class SecurityService {

    private static final int MAX_FAILED_ATTEMPTS = 3;
    private static final int LOCKOUT_MINUTES = 5;
    private static final int TOKEN_EXPIRY_SECONDS = 120; // 2 minutes

    private final UserDao userDao;
    private final Map<String, SecurityToken> activeTokens = new ConcurrentHashMap<>();

    public SecurityService(UserDao userDao) {
        this.userDao = userDao;
    }

    public static class VerificationResult {
        private final boolean success;
        private final String message;
        private final SecurityToken token;
        private final boolean locked;
        private final long remainingLockSeconds;

        public VerificationResult(boolean success, String message, SecurityToken token, boolean locked, long remainingLockSeconds) {
            this.success = success;
            this.message = message;
            this.token = token;
            this.locked = locked;
            this.remainingLockSeconds = remainingLockSeconds;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getMessage() {
            return message;
        }

        public SecurityToken getToken() {
            return token;
        }

        public boolean isLocked() {
            return locked;
        }

        public long getRemainingLockSeconds() {
            return remainingLockSeconds;
        }
    }

    /**
     * Authenticates a user's password for a specific sensitive operation.
     * If valid, generates a one-time SecurityToken for the service layer.
     */
    public synchronized VerificationResult verifyPassword(String userId, String password, String operationType) {
        Optional<User> userOpt = userDao.findById(userId);
        if (userOpt.isEmpty()) {
            return new VerificationResult(false, "User not found.", null, false, 0);
        }

        User user = userOpt.get();

        // 1. Check if user is locked out
        if (user.isLocked()) {
            long secondsLeft = Duration.between(LocalDateTime.now(), user.getLockedUntil()).getSeconds();
            return new VerificationResult(false, "Account is temporarily locked due to 3 failed attempts. Try again in " + secondsLeft + "s.", null, true, secondsLeft);
        }

        // If lock expired, clear lock status
        if (user.getLockedUntil() != null && LocalDateTime.now().isAfter(user.getLockedUntil())) {
            user.setLockedUntil(null);
            user.setFailedAttempts(0);
            userDao.update(user);
        }

        // 2. Verify password using stored algorithm (PBKDF2-HMAC-SHA256 or legacy SHA-256)
        boolean passwordMatches;
        try {
            passwordMatches = PasswordSecurityUtil.verifyPassword(password, user);
        } catch (SecurityException e) {
            return new VerificationResult(false, "Account credentials are incompatible. Please contact support.", null, false, 0);
        }

        // 3. Verify match
        if (passwordMatches) {
            // Success: Reset failed attempts
            user.setFailedAttempts(0);
            user.setLockedUntil(null);
            userDao.update(user);

            // Generate single-use token
            String tokenValue = UUID.randomUUID().toString();
            LocalDateTime expiry = LocalDateTime.now().plusSeconds(TOKEN_EXPIRY_SECONDS);
            SecurityToken token = new SecurityToken(tokenValue, userId, operationType, expiry);
            activeTokens.put(tokenValue, token);

            return new VerificationResult(true, "Verification successful.", token, false, 0);
        } else {
            // Failure: Increment failed attempts
            int attempts = user.getFailedAttempts() + 1;
            user.setFailedAttempts(attempts);

            if (attempts >= MAX_FAILED_ATTEMPTS) {
                user.setLockedUntil(LocalDateTime.now().plusMinutes(LOCKOUT_MINUTES));
                userDao.update(user);
                return new VerificationResult(false, "Account locked for 5 minutes due to 3 consecutive failed attempts.", null, true, LOCKOUT_MINUTES * 60L);
            } else {
                userDao.update(user);
                int remainingAttempts = MAX_FAILED_ATTEMPTS - attempts;
                return new VerificationResult(false, "Incorrect password. " + remainingAttempts + " attempt(s) remaining before temporary lockout.", null, false, 0);
            }
        }
    }

    /**
     * Validates and consumes a single-use token.
     * Prevents token reuse for unrelated operations or repeat attacks.
     */
    public synchronized boolean validateAndConsumeToken(SecurityToken token, String userId, String operationType) {
        if (token == null || token.getToken() == null) return false;

        SecurityToken registered = activeTokens.get(token.getToken());
        if (registered == null) return false;

        if (registered.isValid(userId, operationType)) {
            registered.markUsed();
            activeTokens.remove(token.getToken()); // Remove to prevent reuse
            return true;
        }

        return false;
    }

    /**
     * Resets lockout for testing or administrative purposes.
     */
    public synchronized void unlockUser(String userId) {
        userDao.findById(userId).ifPresent(user -> {
            user.setFailedAttempts(0);
            user.setLockedUntil(null);
            userDao.update(user);
        });
    }
}

