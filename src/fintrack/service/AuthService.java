package fintrack.service;

import fintrack.dao.AccountDao;
import fintrack.dao.SecurityStateDao;
import fintrack.dao.UserDao;
import fintrack.model.SecurityState;
import fintrack.model.User;
import fintrack.util.PasswordSecurityUtil;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Handles user authentication, registration, lockout checking, and active
 * session state.
 */
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 3;
    private static final int LOCKOUT_MINUTES = 5;

    private final UserDao userDao;
    private final AccountDao accountDao;
    private final SecurityStateDao securityStateDao;
    private User currentUser;

    public static class LoginResult {
        private final boolean success;
        private final String message;
        private final User user;
        private final boolean isLocked;
        private final long remainingLockSeconds;

        public LoginResult(boolean success, String message, User user, boolean isLocked, long remainingLockSeconds) {
            this.success = success;
            this.message = message;
            this.user = user;
            this.isLocked = isLocked;
            this.remainingLockSeconds = remainingLockSeconds;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getMessage() {
            return message;
        }

        public User getUser() {
            return user;
        }

        public boolean isLocked() {
            return isLocked;
        }

        public long getRemainingLockSeconds() {
            return remainingLockSeconds;
        }
    }

    public AuthService(UserDao userDao, AccountDao accountDao) {
        this(userDao, accountDao, null);
    }

    public AuthService(UserDao userDao, AccountDao accountDao, SecurityStateDao securityStateDao) {
        this.userDao = userDao;
        this.accountDao = accountDao;
        this.securityStateDao = securityStateDao;
        // Default login as Alex Morgan for demo experience (InMemoryDataStore only).
        // JDBC DAOs use numeric BIGINT IDs; "user-alex" is a string ID that IdConverter
        // rejects.
        try {
            userDao.findById("user-alex").ifPresent(user -> this.currentUser = user);
        } catch (IllegalArgumentException ignored) {
            // Not a string-ID store (e.g. JDBC); no default user to load.
        }
    }

    public synchronized LoginResult authenticate(String paymentIdOrMobile, String password) {
        if (paymentIdOrMobile == null || paymentIdOrMobile.trim().isEmpty()) {
            return new LoginResult(false, "Please enter your FinTrack ID or Mobile Number.", null, false, 0);
        }
        if (password == null || password.trim().isEmpty()) {
            return new LoginResult(false, "Please enter your password.", null, false, 0);
        }

        Optional<User> userOpt = userDao.findByEmail(paymentIdOrMobile.trim());
        if (userOpt.isEmpty()) {
            userOpt = userDao.findByPaymentId(paymentIdOrMobile.trim());
        }
        if (userOpt.isEmpty()) {
            userOpt = userDao.findByMobileNumber(paymentIdOrMobile.trim());
        }

        if (userOpt.isEmpty()) {
            return new LoginResult(false, "Account not found for '" + paymentIdOrMobile + "'.", null, false, 0);
        }

        User user = userOpt.get();

        // 1. Enforce account status before any password verification.
        // BLOCKED and INACTIVE accounts must never authenticate, even with the
        // correct password. This is enforced in the service layer so it cannot
        // be bypassed by calling AuthService directly.
        String accountStatus = user.getAccountStatus();
        if (accountStatus != null && !"ACTIVE".equalsIgnoreCase(accountStatus.trim())) {
            String status = accountStatus.trim().toUpperCase();
            String message;
            if ("BLOCKED".equals(status)) {
                message = "This account has been blocked. Please contact support.";
            } else if ("INACTIVE".equals(status)) {
                message = "This account is inactive. Please contact support.";
            } else {
                message = "This account is not active. Please contact support.";
            }
            return new LoginResult(false, message, null, false, 0);
        }

        // 2. Check if user account is locked (persistent security_state takes
        // precedence when configured)
        if (securityStateDao != null) {
            Optional<SecurityState> stateOpt = securityStateDao.findByUserId(user.getUserId());
            if (stateOpt.isPresent() && stateOpt.get().isLocked()) {
                long secondsLeft = Math.max(1,
                        Duration.between(LocalDateTime.now(), stateOpt.get().getLockedUntil()).getSeconds());
                return new LoginResult(false,
                        "Account locked due to 3 failed attempts. Try again in " + secondsLeft + "s.", null, true,
                        secondsLeft);
            }
        }
        if (user.isLocked()) {
            long secondsLeft = Duration.between(LocalDateTime.now(), user.getLockedUntil()).getSeconds();
            return new LoginResult(false, "Account locked due to 3 failed attempts. Try again in " + secondsLeft + "s.",
                    null, true, secondsLeft);
        }

        // If lock expired, clear lock status
        if (user.getLockedUntil() != null && LocalDateTime.now().isAfter(user.getLockedUntil())) {
            user.setLockedUntil(null);
            user.setFailedAttempts(0);
            userDao.update(user);
        }

        // 3. Verify password using the stored algorithm (PBKDF2 or SHA-256 legacy)
        boolean passwordMatches;
        try {
            passwordMatches = PasswordSecurityUtil.verifyPassword(password, user);
        } catch (SecurityException e) {
            // Unsupported algorithm or malformed credentials — reject without fallback
            return new LoginResult(false, "Account credentials are incompatible. Please contact support.", null, false,
                    0);
        }

        if (passwordMatches) {
            if (securityStateDao != null) {
                securityStateDao.resetFailedAttempts(user.getUserId());
            }
            user.setFailedAttempts(0);
            user.setLockedUntil(null);
            userDao.update(user);
            this.currentUser = user;
            return new LoginResult(true, "Login successful.", user, false, 0);
        } else {
            if (securityStateDao != null) {
                securityStateDao.recordFailedAttempt(user.getUserId());
                Optional<SecurityState> after = securityStateDao.findByUserId(user.getUserId());
                if (after.isPresent() && after.get().isLocked()) {
                    return new LoginResult(false, "Account locked for 5 minutes due to 3 consecutive failed attempts.",
                            null, true, LOCKOUT_MINUTES * 60L);
                }
                int remaining = Math.max(1,
                        MAX_FAILED_ATTEMPTS - after.map(SecurityState::getFailedAttempts).orElse(1));
                return new LoginResult(false, "Incorrect password. " + remaining + " attempt(s) remaining.", null,
                        false, 0);
            }
            int attempts = user.getFailedAttempts() + 1;
            user.setFailedAttempts(attempts);

            if (attempts >= MAX_FAILED_ATTEMPTS) {
                user.setLockedUntil(LocalDateTime.now().plusMinutes(LOCKOUT_MINUTES));
                userDao.update(user);
                return new LoginResult(false, "Account locked for 5 minutes due to 3 consecutive failed attempts.",
                        null, true, LOCKOUT_MINUTES * 60L);
            } else {
                userDao.update(user);
                int remaining = MAX_FAILED_ATTEMPTS - attempts;
                return new LoginResult(false, "Incorrect password. " + remaining + " attempt(s) remaining.", null,
                        false, 0);
            }
        }
    }

    public synchronized boolean login(String paymentIdOrMobile, String password) {
        LoginResult res = authenticate(paymentIdOrMobile, password);
        return res.isSuccess();
    }

    public synchronized void logout() {
        this.currentUser = null;
    }

    public synchronized User getCurrentUser() {
        return currentUser;
    }

    public synchronized void setCurrentUser(User user) {
        this.currentUser = user;
    }

    public synchronized void switchUser(String userId) {
        userDao.findById(userId).ifPresent(user -> this.currentUser = user);
    }
}
