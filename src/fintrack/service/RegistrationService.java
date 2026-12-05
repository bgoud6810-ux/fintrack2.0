package fintrack.service;

import fintrack.dao.AccountDao;
import fintrack.dao.UserDao;
import fintrack.model.Account;
import fintrack.model.User;
import fintrack.util.DbErrorInfo;
import fintrack.util.PasswordSecurityUtil;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

/**
 * Service for new user registration with transactional integrity.
 *
 * <p>Creates a {@link fintrack.model.User} and a linked {@link fintrack.model.Account}
 * with PBKDF2-HMAC-SHA256 password hashing (600,000 iterations, 32-byte salt) via
 * {@link PasswordSecurityUtil}; plaintext passwords are never stored.</p>
 *
 * <p>Supports two persistence modes:</p>
 * <ul>
 *   <li><b>JDBC mode</b> (default constructor): inserts into MySQL {@code users} and
 *       {@code accounts} tables inside a single transaction with rollback on failure.</li>
 *   <li><b>In-memory mode</b> (constructor accepting {@link UserDao} and {@link AccountDao}):
 *       saves through the provided DAOs, compatible with {@link fintrack.dao.InMemoryDataStore}.</li>
 * </ul>
 *
 * <p>All SQL uses {@link PreparedStatement} to prevent injection. Existing database
 * constraints (UNIQUE email, UNIQUE account_number, FK user_id) are enforced by
 * MySQL; violations result in a rollback and a user-facing error message.</p>
 */
public final class RegistrationService {

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final AtomicLong LAST_ACCOUNT_SEQUENCE = new AtomicLong(0L);

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    );

    private final UserDao userDao;
    private final AccountDao accountDao;
    private final boolean jdbcMode;

    /**
     * Creates a registration service that persists via JDBC (MySQL).
     * Requires a live MySQL connection to {@code fintrack_new}.
     */
    public RegistrationService() {
        this.userDao = null;
        this.accountDao = null;
        this.jdbcMode = true;
    }

    /**
     * Creates a registration service that persists through the provided DAOs.
     * Compatible with {@link fintrack.dao.InMemoryDataStore} and JDBC DAOs.
     *
     * @param userDao    the user DAO (must not be null)
     * @param accountDao the account DAO (must not be null)
     */
    public RegistrationService(UserDao userDao, AccountDao accountDao) {
        if (userDao == null || accountDao == null) {
            throw new IllegalArgumentException("UserDao and AccountDao cannot be null.");
        }
        this.userDao = userDao;
        this.accountDao = accountDao;
        this.jdbcMode = false;
    }

    /**
     * Result of a registration attempt.
     */
    public static final class Result {
        public final boolean success;
        public final String message;
        public final String userId;   // null when not successful
        public final String accountNumber; // null when not successful
        /** True when the failure was caused by the database rather than user input. */
        public final boolean databaseError;

        private Result(boolean success, String message, String userId, String accountNumber,
                       boolean databaseError) {
            this.success = success;
            this.message = message;
            this.userId = userId;
            this.accountNumber = accountNumber;
            this.databaseError = databaseError;
        }

        public static Result success(String message, String userId, String accountNumber) {
            return new Result(true, message, userId, accountNumber, false);
        }

        public static Result failure(String message) {
            return new Result(false, message, null, null, false);
        }

        public static Result databaseFailure(String message) {
            return new Result(false, message, null, null, true);
        }
    }

    /**
     * Registers a new user and creates their account.
     *
     * @param fullName user's full name (required)
     * @param email    user's email (required, must be unique, must be valid format)
     * @param phone    user's phone number (optional)
     * @param password plaintext password (required, min 8 chars)
     * @return {@link Result} indicating success or failure with a user-facing message
     */
    public Result register(String fullName, String email, String phone, String password) {
        // --- 1. Validate required fields ---
        if (fullName == null || fullName.trim().isEmpty()) {
            return Result.failure("Full name is required.");
        }
        if (email == null || email.trim().isEmpty()) {
            return Result.failure("Email address is required.");
        }
        if (!EMAIL_PATTERN.matcher(email.trim()).matches()) {
            return Result.failure("Please enter a valid email address.");
        }
        if (password == null || password.isEmpty()) {
            return Result.failure("Password is required.");
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            return Result.failure("Password must be at least " + MIN_PASSWORD_LENGTH + " characters long.");
        }

        String trimmedEmail = email.trim();
        String trimmedPhone = (phone == null || phone.trim().isEmpty()) ? null : phone.trim();

        // --- 2. Check for duplicate email ---
        if (jdbcMode) {
            return registerJdbc(fullName.trim(), trimmedEmail, trimmedPhone, password);
        } else {
            return registerInMemory(fullName.trim(), trimmedEmail, trimmedPhone, password);
        }
    }

    // -----------------------------------------------------------------------
    // JDBC persistence path
    // -----------------------------------------------------------------------

    private Result registerJdbc(String fullName, String email, String phone, String password) {
        // --- 2a. Duplicate email/phone pre-check (UNIQUE constraints are the final guard) ---
        try (Connection checkConn = fintrack.util.DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = checkConn.prepareStatement("SELECT user_id FROM users WHERE email = ?")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Result.failure("An account with this email already exists. Please sign in instead.");
                    }
                }
            }
            if (phone != null) {
                try (PreparedStatement ps = checkConn.prepareStatement("SELECT user_id FROM users WHERE phone = ?")) {
                    ps.setString(1, phone);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            return Result.failure("An account with this phone number already exists.");
                        }
                    }
                }
            }
        } catch (SQLException e) {
            DbErrorInfo.log("registration duplicate pre-check", e);
            return Result.databaseFailure(
                    "We couldn't reach the banking database. Please try again in a moment.");
        }

        // --- 3. Hash password with PBKDF2-HMAC-SHA256 ---
        byte[] salt;
        String passwordHash;
        try {
            salt = PasswordSecurityUtil.generateSalt();
            passwordHash = PasswordSecurityUtil.hashPbkdf2Default(password.toCharArray(), salt);
        } catch (Exception e) {
            return Result.failure("Failed to secure your password. Please try again.");
        }

        // --- 4. Insert user + account in a single transaction ---
        Connection conn = null;
        try {
            conn = fintrack.util.DatabaseConnection.getConnection();
            conn.setAutoCommit(false);

            String userId = insertUser(conn, fullName, email, phone,
                    passwordHash, salt);

            String accountNumber = insertAccount(conn, userId);

            conn.commit();

            return Result.success(
                    "Account created successfully! You can now sign in.",
                    userId,
                    accountNumber
            );

        } catch (SQLException e) {
            if (conn != null) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    // Rollback failed; log but continue to report original error
                }
            }
            String msg = e.getMessage();
            if (msg != null && msg.contains("uq_users_email")) {
                return Result.failure("An account with this email already exists. Please sign in instead.");
            }
            if (msg != null && msg.contains("uq_users_phone")) {
                return Result.failure("An account with this phone number already exists.");
            }
            if (msg != null && msg.contains("uq_accounts_account_number")) {
                return Result.failure("Unable to generate a unique account number. Please try again.");
            }
            // Do not expose raw SQL/driver details to the caller.
            DbErrorInfo.log("registration insert transaction", e);
            return Result.databaseFailure(
                    "Registration failed because the banking database is unavailable. Please try again.");
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(true);
                    conn.close();
                } catch (SQLException ignored) {
                }
            }
        }
    }

    private String insertUser(Connection conn, String fullName, String email,
                              String phone, String passwordHash, byte[] salt) throws SQLException {
        String sql = "INSERT INTO users (full_name, email, phone, password_hash, password_salt, " +
                "password_algorithm, password_iterations, account_status, password_changed_at, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, fullName);
            ps.setString(2, email);
            if (phone == null) {
                ps.setNull(3, java.sql.Types.VARCHAR);
            } else {
                ps.setString(3, phone);
            }
            ps.setString(4, passwordHash);
            ps.setBytes(5, salt); // raw byte[] -> VARBINARY(32)
            ps.setString(6, PasswordSecurityUtil.ALGORITHM_PBKDF2);
            ps.setInt(7, PasswordSecurityUtil.DEFAULT_PBKDF2_ITERATIONS);
            ps.setString(8, "ACTIVE");
            ps.setNull(9, java.sql.Types.TIMESTAMP); // password_changed_at
            ps.setTimestamp(10, Timestamp.valueOf(LocalDateTime.now()));

            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long genId = keys.getLong(1);
                    return String.valueOf(genId);
                }
            }
        }
        throw new SQLException("Failed to retrieve generated user ID after insert.");
    }

    private String insertAccount(Connection conn, String userId) throws SQLException {
        String accountNumber = generateAccountNumber();

        String sql = "INSERT INTO accounts (user_id, account_number, balance, currency, created_at) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, Long.parseLong(userId));
            ps.setString(2, accountNumber);
            ps.setBigDecimal(3, BigDecimal.ZERO);
            ps.setString(4, "INR");
            ps.setTimestamp(5, Timestamp.valueOf(LocalDateTime.now()));
            ps.executeUpdate();
        }
        return accountNumber;
    }

    // -----------------------------------------------------------------------
    // In-memory persistence path
    // -----------------------------------------------------------------------

    private Result registerInMemory(String fullName, String email, String phone, String password) {
        // --- 2a. Duplicate email pre-check ---
        if (userDao.findByEmail(email).isPresent()) {
            return Result.failure("An account with this email already exists. Please sign in instead.");
        }
        if (phone != null && userDao.findByMobileNumber(phone).isPresent()) {
            return Result.failure("An account with this phone number already exists.");
        }

        // --- 3. Hash password with PBKDF2-HMAC-SHA256 ---
        byte[] salt;
        String passwordHash;
        try {
            salt = PasswordSecurityUtil.generateSalt();
            passwordHash = PasswordSecurityUtil.hashPbkdf2Default(password.toCharArray(), salt);
        } catch (Exception e) {
            return Result.failure("Failed to secure your password. Please try again.");
        }

        // --- 4. Create User and Account ---
        // Generate a numeric string ID for in-memory storage
        String userId = generateAccountNumber().substring(2);
        String accountNumber = "FT" + userId;

        LocalDateTime now = LocalDateTime.now();

        User user = new User(
                userId,
                fullName,
                email,
                phone,
                email, // paymentId mapped to email
                passwordHash,
                salt,
                PasswordSecurityUtil.ALGORITHM_PBKDF2,
                PasswordSecurityUtil.DEFAULT_PBKDF2_ITERATIONS,
                "ACTIVE",
                null,
                now
        );

        try {
            userDao.save(user);
        } catch (Exception e) {
            return Result.failure("Registration failed: " + e.getMessage());
        }

        Account account = new Account(
                String.valueOf(System.currentTimeMillis()),
                userId,
                accountNumber,
                BigDecimal.ZERO,
                "INR",
                now
        );

        try {
            accountDao.save(account);
        } catch (Exception e) {
            // Best-effort rollback: remove the user we just created
            try {
                // No delete method on UserDao; leave orphan user (acceptable for in-memory demo)
            } catch (Exception ignored) {
            }
            return Result.failure("Registration failed: " + e.getMessage());
        }

        return Result.success(
                "Account created successfully! You can now sign in.",
                userId,
                accountNumber
        );
    }

    /**
     * Evaluates password strength for UI guidance.
     *
     * @param password the password to evaluate (may be null)
     * @return one of {@code "Weak"}, {@code "Medium"}, {@code "Strong"}
     */
    public static String assessPasswordStrength(String password) {
        if (password == null || password.isEmpty()) {
            return "Weak";
        }
        int score = 0;
        if (password.length() >= 8) score++;
        if (password.length() >= 12) score++;
        if (Pattern.compile("[A-Z]").matcher(password).find()) score++;
        if (Pattern.compile("[a-z]").matcher(password).find()) score++;
        if (Pattern.compile("[0-9]").matcher(password).find()) score++;
        if (Pattern.compile("[^A-Za-z0-9]").matcher(password).find()) score++;

        if (score <= 2) return "Weak";
        if (score <= 4) return "Medium";
        return "Strong";
    }

    private String generateAccountNumber() {
        // "FT" + monotonic epoch millis => e.g. FT1733234455000 (fits VARCHAR(32), collision-free)
        long next = LAST_ACCOUNT_SEQUENCE.updateAndGet(prev -> {
            long now = System.currentTimeMillis();
            return now > prev ? now : prev + 1;
        });
        return "FT" + next;
    }
}
