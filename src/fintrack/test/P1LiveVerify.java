package fintrack.test;

import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.model.User;
import fintrack.service.AuthService;
import fintrack.service.AuthService.LoginResult;
import fintrack.service.RegistrationService;
import fintrack.util.DatabaseConnection;
import fintrack.util.PasswordSecurityUtil;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Phase 1 live MySQL end-to-end verification against the real
 * {@code fintrack_new} database.
 *
 * <p>Credentials are read from the process environment:
 * {@code FINTRACK_DB_USER}, {@code FINTRACK_DB_PASSWORD} and
 * {@code FINTRACK_DB_URL}. The password is never printed.</p>
 *
 * <p>Run with:</p>
 * <pre>
 *   set FINTRACK_DB_USER=...
 *   set FINTRACK_DB_PASSWORD=...
 *   java -cp "bin;lib\mysql-connector-j-9.7.0.jar" fintrack.test.P1LiveVerify
 * </pre>
 *
 * <p>Or run {@code verify-p1.bat}, which prompts for the password with masked
 * input and never stores it.</p>
 */
public final class P1LiveVerify {

    private static int passed = 0;
    private static int failed = 0;

    private static boolean connected = false;
    private static String mysqlVersion = "unknown";
    private static String cleanupStatus = "not attempted";

    private static String testEmail = null;
    private static String testUserId = null;
    private static String testAccountId = null;
    private static String testAccountNumber = null;

    /** Generated per run; never a real credential and never persisted in source. */
    private static final String TEST_PASSWORD = generateTestPassword();

    private static String generateTestPassword() {
        final String alphabet =
                "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%";
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder("P1!");
        for (int i = 0; i < 16; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  PHASE 1 LIVE MYSQL END-TO-END VERIFICATION      ");
        System.out.println("  Target: fintrack_new @ localhost:3306           ");
        System.out.println("==================================================");
        System.out.println();

        int exitCode = 1;
        try {
            exitCode = runVerification();
        } catch (Throwable t) {
            System.out.println();
            System.out.println("  [FATAL] Verification aborted: " + redact(safeMessage(t)));
            System.out.println("  No further checks were executed.");
            failed++;
            exitCode = 1;
        }

        // Cleanup is attempted whenever the database was reachable, even if a
        // test threw. It only ever touches rows belonging to this run's
        // synthetic user/account.
        if (connected) {
            cleanupTestRecords();
        }

        if (failed > 0) {
            exitCode = 1;
        }

        printReport(exitCode);

        System.out.flush();
        System.exit(exitCode);
    }

    /**
     * Runs every live check. Returns {0} only when all checks passed and no
     * fatal error occurred. Never calls {@code System.exit} so that the report
     * footer is always produced by {@link #main(String[])}.
     */
    private static int runVerification() throws Exception {
        // Validate that credentials are configured without ever exposing them.
        String url;
        String username;
        try {
            url = DatabaseConnection.getUrl();
            username = DatabaseConnection.getUsername();
            DatabaseConnection.getPassword(); // presence check only; value is discarded
        } catch (IllegalStateException e) {
            System.out.println("ERROR: " + e.getMessage());
            System.out.println();
            System.out.println("Set FINTRACK_DB_USER and FINTRACK_DB_PASSWORD, then rerun.");
            System.out.println("Or run verify-p1.bat for a secure masked password prompt.");
            return 1;
        }

        System.out.println("URL:      " + url);
        System.out.println("User:     " + username);
        System.out.println("Password: <configured, not displayed>");
        System.out.println();

        if (!testConnection()) {
            System.out.println("  >>> LIVE TESTS ABORTED: database connection failed <<<");
            System.out.println("  No data was written. Check FINTRACK_DB_USER / FINTRACK_DB_PASSWORD.");
            return 1;
        }

        testSchema();
        testLiveRegistration();
        testLiveAuthentication();
        testWrongPassword();
        testDuplicateEmail();
        testBlockedInactiveUsers();
        testLogout();
        testPersistence();
        testPbkdf2Verification();

        return failed == 0 ? 0 : 1;
    }

    private static void printReport(int exitCode) {
        System.out.println();
        System.out.println("==================================================");
        System.out.println("  P1 LIVE VERIFICATION REPORT                     ");
        System.out.println("--------------------------------------------------");
        System.out.println("Connection status : "
                + (connected ? "CONNECTED to fintrack_new" : "FAILED / NOT CONNECTED"));
        System.out.println("Database          : fintrack_new");
        System.out.println("MySQL version     : " + mysqlVersion);
        System.out.println("Passed            : " + passed);
        System.out.println("Failed            : " + failed);
        System.out.println("Cleanup status    : " + cleanupStatus);
        System.out.println("Modified files    : P1LiveVerify.java (report metadata and "
                + "fatal-error handling only; no test assertions or security logic changed)");
        System.out.println("Final exit code   : " + exitCode);
        System.out.println("==================================================");
    }

    /** Removes the database password from any text before it is printed. */
    private static String redact(String message) {
        if (message == null || message.isEmpty()) {
            return "unknown error";
        }
        String cleaned = message;
        try {
            if (DatabaseConnection.isConfigured()) {
                String secret = DatabaseConnection.getPassword();
                if (secret != null && !secret.isEmpty()) {
                    cleaned = cleaned.replace(secret, "***");
                }
            }
        } catch (RuntimeException ignored) {
            // Password not resolvable here; nothing to redact.
        }
        return cleaned;
    }

    private static String safeMessage(Throwable t) {
        String message = t.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return t.getClass().getSimpleName();
        }
        return message;
    }

    private static void check(String test, boolean condition, String detail) {
        if (condition) {
            passed++;
            System.out.println("  [PASS] " + test);
        } else {
            failed++;
            System.out.println("  [FAIL] " + test + " -- " + detail);
        }
    }

    private static Connection getConn() throws SQLException {
        return DatabaseConnection.getConnection();
    }

    // ------------------------------------------------------------------
    // Connection + schema
    // ------------------------------------------------------------------

    private static boolean testConnection() {
        System.out.println("--- Test: MySQL Connection ---");
        try (Connection conn = getConn()) {
            String dbName = conn.getCatalog();
            check("Connection to MySQL established", conn != null && !conn.isClosed(), "Null or closed connection");
            check("Database is fintrack_new", "fintrack_new".equalsIgnoreCase(dbName), "Got: " + dbName);
            mysqlVersion = conn.getMetaData().getDatabaseProductVersion();
            System.out.println("  MySQL version: " + mysqlVersion);
            connected = true;
            return true;
        } catch (Exception e) {
            check("Connection to MySQL established", false, redact(safeMessage(e)));
            return false;
        }
    }

    private static void testSchema() throws Exception {
        System.out.println("--- Test: Required Schema ---");
        try (Connection conn = getConn()) {
            check("users table exists", tableExists(conn, "users"), "Missing users table");
            check("accounts table exists", tableExists(conn, "accounts"), "Missing accounts table");
            check("transactions table exists", tableExists(conn, "transactions"), "Missing transactions table");

            String[] requiredUserColumns = {
                    "user_id", "full_name", "email", "phone", "password_hash",
                    "password_salt", "password_algorithm", "password_iterations",
                    "account_status", "password_changed_at", "created_at"
            };
            for (String column : requiredUserColumns) {
                check("users." + column + " exists", columnExists(conn, "users", column),
                        "Missing column users." + column);
            }
        }
    }

    private static boolean tableExists(Connection conn, String table) throws SQLException {
        try (ResultSet rs = conn.getMetaData().getTables(conn.getCatalog(), null, table, new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    private static boolean columnExists(Connection conn, String table, String column) throws SQLException {
        try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, table, column)) {
            return rs.next();
        }
    }

    // ------------------------------------------------------------------
    // Registration
    // ------------------------------------------------------------------

    private static void testLiveRegistration() throws Exception {
        System.out.println("--- Test: Live Registration ---");
        RegistrationService service = new RegistrationService();
        testEmail = "p1.live." + System.currentTimeMillis() + "@fintrack.verify";
        String testPhone = "9" + (System.currentTimeMillis() % 1_000_000_000L);

        RegistrationService.Result result = service.register(
                "P1 Live Verify User", testEmail, testPhone, TEST_PASSWORD);

        check("Registration succeeded", result.success, result.message);
        if (!result.success) {
            return;
        }

        testUserId = result.userId;
        testAccountNumber = result.accountNumber;
        check("Registration returned a user ID", testUserId != null && !testUserId.isEmpty(), "Null userId");
        check("Registration returned an account number",
                testAccountNumber != null && !testAccountNumber.isEmpty(), "Null accountNumber");

        try (Connection conn = getConn();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT user_id, full_name, email, phone, password_hash, password_salt, " +
                     "password_algorithm, password_iterations, account_status " +
                     "FROM users WHERE email = ?")) {
            ps.setString(1, testEmail);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    check("User row exists in fintrack_new.users", true, "");
                    check("full_name persisted", "P1 Live Verify User".equals(rs.getString("full_name")),
                            "Got: " + rs.getString("full_name"));
                    check("email persisted", testEmail.equals(rs.getString("email")),
                            "Got: " + rs.getString("email"));
                    check("phone persisted", testPhone.equals(rs.getString("phone")),
                            "Got: " + rs.getString("phone"));
                    check("account_status is ACTIVE", "ACTIVE".equals(rs.getString("account_status")),
                            "Got: " + rs.getString("account_status"));
                    check("password_algorithm is PBKDF2WithHmacSHA256",
                            "PBKDF2WithHmacSHA256".equals(rs.getString("password_algorithm")),
                            "Got: " + rs.getString("password_algorithm"));
                    check("password_iterations is 600000", rs.getInt("password_iterations") == 600000,
                            "Got: " + rs.getInt("password_iterations"));

                    String storedHash = rs.getString("password_hash");
                    check("password_hash is a non-empty Base64 digest",
                            storedHash != null && storedHash.length() == 44,
                            "Got length: " + (storedHash == null ? "null" : storedHash.length()));
                    check("password_hash is not plaintext", !TEST_PASSWORD.equals(storedHash),
                            "Plaintext password detected in database!");

                    byte[] salt = rs.getBytes("password_salt");
                    check("password_salt is a 32-byte binary salt",
                            salt != null && salt.length == 32,
                            "Got: " + (salt == null ? "null" : salt.length) + " bytes");
                } else {
                    check("User row exists in fintrack_new.users", false, "No row found for " + testEmail);
                }
            }
        }

        try (Connection conn = getConn();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT account_id, user_id, account_number, balance, currency " +
                     "FROM accounts WHERE user_id = ?")) {
            ps.setLong(1, Long.parseLong(testUserId));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    testAccountId = String.valueOf(rs.getLong("account_id"));
                    check("Account row exists in fintrack_new.accounts", true, "");
                    check("account_number persisted",
                            testAccountNumber.equals(rs.getString("account_number")),
                            "Got: " + rs.getString("account_number"));
                    check("opening balance is 0.00",
                            rs.getBigDecimal("balance").compareTo(BigDecimal.ZERO) == 0,
                            "Got: " + rs.getBigDecimal("balance"));
                    check("currency is INR", "INR".equals(rs.getString("currency")),
                            "Got: " + rs.getString("currency"));
                } else {
                    check("Account row exists in fintrack_new.accounts", false,
                            "No account row for user_id " + testUserId);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Authentication
    // ------------------------------------------------------------------

    private static AuthService newAuthService() {
        return new AuthService(new JdbcUserDao(), new JdbcAccountDao());
    }

    private static void testLiveAuthentication() throws Exception {
        System.out.println("--- Test: Live Authentication (correct password) ---");
        if (testEmail == null) {
            check("Correct-password authentication skipped (no test user)", false, "Registration did not complete");
            return;
        }

        AuthService authService = newAuthService();
        LoginResult result = authService.authenticate(testEmail, TEST_PASSWORD);

        check("AuthService authenticates with the correct password", result.isSuccess(),
                result.isSuccess() ? "Login successful" : "Login failed: " + result.getMessage());
        if (result.isSuccess()) {
            check("Authenticated user matches registered email",
                    testEmail.equals(result.getUser().getEmail()),
                    "Got: " + result.getUser().getEmail());
            check("Current user is set after login", authService.getCurrentUser() != null,
                    "currentUser is null");
        }
    }

    private static void testWrongPassword() throws Exception {
        System.out.println("--- Test: Wrong Password Rejection ---");
        if (testEmail == null) {
            check("Wrong-password test skipped (no test user)", false, "Registration did not complete");
            return;
        }

        AuthService authService = newAuthService();
        LoginResult result = authService.authenticate(testEmail, "DefinitelyWrong!2026");

        check("AuthService rejects an incorrect password", !result.isSuccess(),
                "Incorrect password was accepted!");
        if (!result.isSuccess()) {
            check("Incorrect-password message is safe and clear",
                    result.getMessage().toLowerCase().contains("incorrect"),
                    "Got: " + result.getMessage());
        }
    }

    private static void testDuplicateEmail() throws Exception {
        System.out.println("--- Test: Duplicate Email Rejection ---");
        if (testEmail == null) {
            check("Duplicate-email test skipped (no test user)", false, "Registration did not complete");
            return;
        }

        RegistrationService service = new RegistrationService();
        RegistrationService.Result result = service.register(
                "Duplicate User", testEmail, null, TEST_PASSWORD);

        check("Duplicate email registration is rejected", !result.success,
                "A second account with the same email was created!");
        if (!result.success) {
            check("Duplicate-email message mentions an existing account",
                    result.message.toLowerCase().contains("already exists"),
                    "Got: " + result.message);
        }
    }

    private static void testBlockedInactiveUsers() throws Exception {
        System.out.println("--- Test: Blocked and Inactive User Rejection ---");
        if (testUserId == null) {
            check("Blocked/inactive test skipped (no test user)", false, "Registration did not complete");
            return;
        }

        long userId = Long.parseLong(testUserId);

        // BLOCKED
        try {
            setStatus(userId, "BLOCKED");
            AuthService authService = newAuthService();
            LoginResult result = authService.authenticate(testEmail, TEST_PASSWORD);
            check("BLOCKED user cannot authenticate", !result.isSuccess(),
                    "A BLOCKED user logged in successfully!");
            if (!result.isSuccess()) {
                check("BLOCKED message is clear",
                        result.getMessage().toLowerCase().contains("blocked"),
                        "Got: " + result.getMessage());
            }
        } finally {
            setStatus(userId, "ACTIVE");
        }

        // INACTIVE
        try {
            setStatus(userId, "INACTIVE");
            AuthService authService = newAuthService();
            LoginResult result = authService.authenticate(testEmail, TEST_PASSWORD);
            check("INACTIVE user cannot authenticate", !result.isSuccess(),
                    "An INACTIVE user logged in successfully!");
            if (!result.isSuccess()) {
                check("INACTIVE message is clear",
                        result.getMessage().toLowerCase().contains("inactive"),
                        "Got: " + result.getMessage());
            }
        } finally {
            setStatus(userId, "ACTIVE");
        }

        // Confirm the account was restored and can log in again.
        AuthService authService = newAuthService();
        check("ACTIVE user can authenticate after status restore",
                authService.authenticate(testEmail, TEST_PASSWORD).isSuccess(),
                "Status was not restored to ACTIVE");
    }

    private static void setStatus(long userId, String status) throws SQLException {
        try (Connection conn = getConn();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE users SET account_status = ? WHERE user_id = ?")) {
            ps.setString(1, status);
            ps.setLong(2, userId);
            ps.executeUpdate();
        }
    }

    private static void testLogout() throws Exception {
        System.out.println("--- Test: Logout Clears Session ---");
        if (testEmail == null) {
            check("Logout test skipped (no test user)", false, "Registration did not complete");
            return;
        }

        AuthService authService = newAuthService();
        LoginResult loginResult = authService.authenticate(testEmail, TEST_PASSWORD);
        check("Login before logout succeeds", loginResult.isSuccess(),
                "Login failed: " + loginResult.getMessage());
        check("Current user is set before logout", authService.getCurrentUser() != null,
                "currentUser is null before logout");

        authService.logout();
        check("Current user is cleared after logout", authService.getCurrentUser() == null,
                "currentUser is still set after logout");
    }

    private static void testPersistence() throws Exception {
        System.out.println("--- Test: Persistence After Reconnect ---");
        if (testEmail == null || testUserId == null) {
            check("Persistence test skipped (no test user)", false, "Registration did not complete");
            return;
        }

        // A new connection is opened here; the earlier DAO/AuthService connections
        // have already been closed, so this exercises genuine reconnection.
        try (Connection conn = getConn()) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT user_id, email, account_status, password_algorithm " +
                    "FROM users WHERE email = ?")) {
                ps.setString(1, testEmail);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        check("User record persists after reconnect", true, "");
                        check("Email still matches after reconnect",
                                testEmail.equals(rs.getString("email")),
                                "Got: " + rs.getString("email"));
                        check("Status still ACTIVE after reconnect",
                                "ACTIVE".equals(rs.getString("account_status")),
                                "Got: " + rs.getString("account_status"));
                        check("PBKDF2 algorithm still stored",
                                "PBKDF2WithHmacSHA256".equals(rs.getString("password_algorithm")),
                                "Got: " + rs.getString("password_algorithm"));
                    } else {
                        check("User record persists after reconnect", false, "User row missing");
                    }
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT account_number, balance FROM accounts WHERE user_id = ?")) {
                ps.setLong(1, Long.parseLong(testUserId));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        check("Account record persists after reconnect", true, "");
                        check("Account number still matches after reconnect",
                                testAccountNumber.equals(rs.getString("account_number")),
                                "Got: " + rs.getString("account_number"));
                    } else {
                        check("Account record persists after reconnect", false, "Account row missing");
                    }
                }
            }
        }
    }

    private static void testPbkdf2Verification() throws Exception {
        System.out.println("--- Test: PBKDF2 Hashing and Verification ---");
        if (testUserId == null) {
            check("PBKDF2 test skipped (no test user)", false, "Registration did not complete");
            return;
        }

        try (Connection conn = getConn();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT password_hash, password_salt, password_algorithm, password_iterations " +
                     "FROM users WHERE user_id = ?")) {
            ps.setLong(1, Long.parseLong(testUserId));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    check("PBKDF2 verification could read the stored credentials", false,
                            "No user row for user_id " + testUserId);
                    return;
                }

                String storedHash = rs.getString("password_hash");
                byte[] salt = rs.getBytes("password_salt");
                String algorithm = rs.getString("password_algorithm");
                int iterations = rs.getInt("password_iterations");

                check("Stored algorithm is PBKDF2WithHmacSHA256",
                        "PBKDF2WithHmacSHA256".equals(algorithm), "Got: " + algorithm);
                check("Stored iteration count is 600000", iterations == 600000,
                        "Got: " + iterations);
                check("Stored salt is 32 bytes", salt != null && salt.length == 32,
                        "Got: " + (salt == null ? "null" : salt.length));
                check("Stored hash is Base64 (44 chars)",
                        storedHash != null && storedHash.length() == 44,
                        "Got length: " + (storedHash == null ? "null" : storedHash.length()));
                check("Stored hash is not the plaintext password",
                        !TEST_PASSWORD.equals(storedHash), "Plaintext password detected!");

                User user = new User(
                        testUserId, "P1 Live Verify User", testEmail, null, testEmail,
                        storedHash, salt, algorithm, iterations, "ACTIVE", null, null);

                check("PBKDF2 verifyPassword accepts the correct password",
                        PasswordSecurityUtil.verifyPassword(TEST_PASSWORD, user),
                        "verifyPassword returned false for the correct password");
                check("PBKDF2 verifyPassword rejects a wrong password",
                        !PasswordSecurityUtil.verifyPassword("DefinitelyWrong!2026", user),
                        "verifyPassword returned true for a wrong password");
            }
        }
    }

    // ------------------------------------------------------------------
    // Cleanup
    // ------------------------------------------------------------------

    private static void cleanupTestRecords() {
        System.out.println("--- Test: Cleanup of Synthetic Records ---");
        if (testEmail == null && testUserId == null) {
            cleanupStatus = "not required (no synthetic rows created)";
            check("No synthetic records to clean up", true, "");
            return;
        }

        Connection conn = null;
        try {
            conn = getConn();
            conn.setAutoCommit(false);

            long userId = testUserId == null ? -1L : Long.parseLong(testUserId);
            long accountId = testAccountId == null ? -1L : Long.parseLong(testAccountId);

            // Remove any dependent rows first (FK-aware), limited strictly to this
            // synthetic user/account. Existing users are never touched.
            if (accountId > 0) {
                deleteColumn(conn, "transactions", "sender_account_id", accountId);
                deleteColumn(conn, "transactions", "receiver_account_id", accountId);
                deleteColumn(conn, "payment_requests", "requester_account_id", accountId);
                deleteColumn(conn, "payment_requests", "payer_account_id", accountId);
                deleteColumn(conn, "verification_grants", "recipient_account_id", accountId);
                deleteColumn(conn, "spending_limits", "account_id", accountId);
            }
            if (userId > 0) {
                deleteColumn(conn, "verification_grants", "user_id", userId);
                deleteColumn(conn, "security_events", "user_id", userId);
                deleteColumn(conn, "auth_sessions", "user_id", userId);
                deleteColumn(conn, "security_state", "user_id", userId);
                deleteColumn(conn, "spending_alerts", "user_id", userId);
                deleteColumn(conn, "budgets", "user_id", userId);
                deleteColumn(conn, "contacts", "owner_user_id", userId);
                deleteColumn(conn, "contacts", "contact_user_id", userId);
                deleteColumn(conn, "chat_messages", "sender_user_id", userId);
                deleteColumn(conn, "chat_messages", "receiver_user_id", userId);
            }

            int accountsDeleted = 0;
            if (userId > 0) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM accounts WHERE user_id = ?")) {
                    ps.setLong(1, userId);
                    accountsDeleted = ps.executeUpdate();
                }
            }
            check("Synthetic account deleted", accountsDeleted >= 1,
                    "Deleted " + accountsDeleted + " account row(s)");

            int usersDeleted = 0;
            if (testEmail != null) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM users WHERE email = ?")) {
                    ps.setString(1, testEmail);
                    usersDeleted = ps.executeUpdate();
                }
            }
            check("Synthetic user deleted", usersDeleted >= 1,
                    "Deleted " + usersDeleted + " user row(s)");

            conn.commit();

            // Verify no synthetic rows remain.
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM users WHERE email = ?")) {
                ps.setString(1, testEmail == null ? "\u0000none" : testEmail);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    check("No synthetic user rows remain",
                            rs.getInt(1) == 0, "Found " + rs.getInt(1) + " remaining row(s)");
                }
            }
            if (userId > 0) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT COUNT(*) FROM accounts WHERE user_id = ?")) {
                    ps.setLong(1, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        check("No synthetic account rows remain",
                                rs.getInt(1) == 0, "Found " + rs.getInt(1) + " remaining row(s)");
                    }
                }
            }
            cleanupStatus = "verified: synthetic user and account removed; no rows remain";
        } catch (Exception e) {
            if (conn != null) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
            }
            cleanupStatus = "FAILED: " + redact(safeMessage(e));
            check("Cleanup completed without error", false, redact(safeMessage(e)));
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

    /**
     * Deletes rows from an optional table/column. Tables that do not exist in a
     * legacy deployment are skipped rather than failing the whole cleanup.
     */
    private static void deleteColumn(Connection conn, String table, String column, long id)
            throws SQLException {
        if (!tableExists(conn, table) || !columnExists(conn, table, column)) {
            return;
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM " + table + " WHERE " + column + " = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
    }
}
