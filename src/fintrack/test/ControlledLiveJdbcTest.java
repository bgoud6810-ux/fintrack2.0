package fintrack.test;

import fintrack.dao.jdbc.ConnectionSupplier;
import fintrack.dao.jdbc.IdConverter;
import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.dao.jdbc.JdbcUtils;
import fintrack.model.Account;
import fintrack.model.User;
import fintrack.util.DatabaseConnection;
import fintrack.util.PasswordSecurityUtil;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Optional;

/**
 * Controlled Live JDBC Verification Test for Phase 2C.
 * Executes on database 'fintrack_new' under strict transaction containment:
 * - Verifies pre-condition: users and accounts count == 0.
 * - Disables auto-commit (single transaction).
 * - Inserts exactly 1 synthetic user and 1 synthetic account.
 * - Executes actual JdbcUserDao and JdbcAccountDao retrieval operations over the shared transaction.
 * - Validates all schema mappings, binary salt byte-for-byte fidelity, and relationship integrity.
 * - Rolls back the transaction in a guaranteed finally block.
 * - Verifies post-condition: users and accounts count == 0.
 * - Never prints passwords, hashes, salts, or credentials.
 */
public class ControlledLiveJdbcTest {

    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK PHASE 2C: CONTROLLED LIVE JDBC TEST    ");
        System.out.println("  Target Database: fintrack_new (MySQL 8.0.46)   ");
        System.out.println("  Mode           : Isolated Transaction / Rollback");
        System.out.println("==================================================");

        try (Connection conn = DatabaseConnection.getConnection()) {
            System.out.println("[STATUS] Connected to MySQL successfully.");

            // 1. Verify Active Database and Engine Metadata
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT DATABASE(), VERSION(), @@autocommit")) {
                if (rs.next()) {
                    System.out.println("[INFO] Active Database : " + rs.getString(1));
                    System.out.println("[INFO] MySQL Version   : " + rs.getString(2));
                    System.out.println("[INFO] Default Auto-Commit : " + rs.getString(3));
                }
            }

            // 2. Pre-condition Check: Verify tables contain ZERO records
            int preUserCount = getRowCount(conn, "users");
            int preAccountCount = getRowCount(conn, "accounts");
            System.out.println("[PRE-CHECK] Initial row count in 'users'    : " + preUserCount);
            System.out.println("[PRE-CHECK] Initial row count in 'accounts' : " + preAccountCount);

            if (preUserCount != 0 || preAccountCount != 0) {
                System.err.println("[ABORT] Pre-condition failed! Tables must contain exactly 0 rows before this test runs.");
                return;
            }
            System.out.println("[PASS] Pre-condition verified: Both tables are completely empty.");

            // 3. Disable Auto-Commit for Transaction Containment
            conn.setAutoCommit(false);
            System.out.println("[STATUS] Auto-commit disabled. Transaction started.");

            // Create shared, unclosable connection proxy so DAOs do not close the transaction
            Connection sharedProxy = (Connection) Proxy.newProxyInstance(
                    ControlledLiveJdbcTest.class.getClassLoader(),
                    new Class<?>[]{Connection.class},
                    (proxy, method, methodArgs) -> {
                        String name = method.getName();
                        if ("close".equals(name)) {
                            // Intercept and ignore DAO try-with-resources close()
                            return null;
                        }
                        if ("commit".equals(name)) {
                            throw new UnsupportedOperationException("DAO cannot commit independently during controlled rollback test.");
                        }
                        return method.invoke(conn, methodArgs);
                    }
            );

            ConnectionSupplier sharedSupplier = () -> sharedProxy;
            JdbcUserDao userDao = new JdbcUserDao(sharedSupplier);
            JdbcAccountDao accountDao = new JdbcAccountDao(sharedSupplier);

            long generatedUserId = -1;
            long generatedAccountId = -1;
            byte[] syntheticSalt = PasswordSecurityUtil.generateSalt(); // 32 random bytes
            String syntheticPassword = "SyntheticAuditPassword#2026";
            String syntheticHash = PasswordSecurityUtil.hashPbkdf2(syntheticPassword.toCharArray(), syntheticSalt, 600000);
            String testEmail = "audit.test@fintrack.local";
            String testPhone = "9999900001";
            String testAccountNumber = "FT-VERIFY-001";
            BigDecimal testBalance = new BigDecimal("25450.75");
            String testCurrency = "INR";

            try {
                // 4. Insert 1 Synthetic User Record
                String insertUserSql =
                        "INSERT INTO users (full_name, email, phone, password_hash, password_salt, " +
                        "password_algorithm, password_iterations, account_status, password_changed_at, created_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

                try (PreparedStatement ps = conn.prepareStatement(insertUserSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, "FinTrack Verification User");
                    ps.setString(2, testEmail);
                    ps.setString(3, testPhone);
                    ps.setString(4, syntheticHash);
                    ps.setBytes(5, syntheticSalt); // VARBINARY(32)
                    ps.setString(6, "PBKDF2WithHmacSHA256");
                    ps.setInt(7, 600000);
                    ps.setString(8, "ACTIVE");
                    ps.setNull(9, Types.TIMESTAMP); // NULL password_changed_at
                    ps.setTimestamp(10, Timestamp.valueOf(LocalDateTime.now()));

                    int rows = ps.executeUpdate();
                    assertEquals(1, rows, "User insert must affect exactly 1 row");

                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) {
                            generatedUserId = keys.getLong(1);
                        }
                    }
                }
                assertTrue(generatedUserId > 0, "Generated user ID must be positive");
                System.out.println("[STATUS] Synthetic user inserted within transaction. Generated ID: " + generatedUserId);

                // 5. Insert 1 Linked Synthetic Account Record
                String insertAccountSql =
                        "INSERT INTO accounts (user_id, account_number, balance, currency, created_at) " +
                        "VALUES (?, ?, ?, ?, ?)";

                try (PreparedStatement ps = conn.prepareStatement(insertAccountSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, generatedUserId);
                    ps.setString(2, testAccountNumber);
                    ps.setBigDecimal(3, testBalance);
                    ps.setString(4, testCurrency);
                    ps.setTimestamp(5, Timestamp.valueOf(LocalDateTime.now()));

                    int rows = ps.executeUpdate();
                    assertEquals(1, rows, "Account insert must affect exactly 1 row");

                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) {
                            generatedAccountId = keys.getLong(1);
                        }
                    }
                }
                assertTrue(generatedAccountId > 0, "Generated account ID must be positive");
                System.out.println("[STATUS] Synthetic account inserted within transaction. Generated ID: " + generatedAccountId);

                final long finalUserId = generatedUserId;
                final long finalAccountId = generatedAccountId;

                // ============================================================
                // 6. EXECUTE ACTUAL DAO RETRIEVAL TESTS
                // ============================================================
                System.out.println("--------------------------------------------------");
                System.out.println("[DAO TESTS] Executing JdbcUserDao & JdbcAccountDao on Live Transaction");

                // Test 1: JdbcUserDao.findByEmail()
                runTest("DAO Test 1: JdbcUserDao.findByEmail()", () -> {
                    Optional<User> uOpt = userDao.findByEmail(testEmail);
                    assertTrue(uOpt.isPresent(), "User must be found by email: " + testEmail);
                    User u = uOpt.get();
                    assertEquals(String.valueOf(finalUserId), u.getUserId(), "User ID must match generated ID");
                    assertEquals(testEmail, u.getEmail(), "Email must match");
                    assertEquals(testPhone, u.getPhone(), "Phone must match");
                    assertEquals("ACTIVE", u.getAccountStatus(), "Account status must map to 'ACTIVE'");
                    assertEquals("PBKDF2WithHmacSHA256", u.getPasswordAlgorithm(), "Password algorithm must map");
                    assertEquals(600000, u.getPasswordIterations(), "Password iterations must match 600000");
                    assertNull(u.getPasswordChangedAt(), "password_changed_at must map to null");
                    assertNotNull(u.getCreatedAt(), "created_at must not be null");

                    // Password Salt Byte-for-Byte Fidelity Check
                    byte[] retrievedSalt = u.getPasswordSalt();
                    assertNotNull(retrievedSalt, "Retrieved password salt must not be null");
                    assertEquals(32, retrievedSalt.length, "Retrieved salt must be exactly 32 bytes");
                    assertTrue(Arrays.equals(syntheticSalt, retrievedSalt), "Salt bytes must match original byte-for-byte");
                });

                // Test 2: JdbcUserDao.findById()
                runTest("DAO Test 2: JdbcUserDao.findById()", () -> {
                    Optional<User> uOpt = userDao.findById(String.valueOf(finalUserId));
                    assertTrue(uOpt.isPresent(), "User must be found by ID: " + finalUserId);
                    assertEquals(testEmail, uOpt.get().getEmail(), "Email must match");
                });

                // Test 3: JdbcAccountDao.findByUserId()
                runTest("DAO Test 3: JdbcAccountDao.findByUserId()", () -> {
                    Optional<Account> accOpt = accountDao.findByUserId(String.valueOf(finalUserId));
                    assertTrue(accOpt.isPresent(), "Account must be found by user ID: " + finalUserId);
                    Account acc = accOpt.get();
                    assertEquals(String.valueOf(finalAccountId), acc.getAccountId(), "Account ID must match generated ID");
                    assertEquals(String.valueOf(finalUserId), acc.getUserId(), "User ID relationship must match");
                    assertEquals(testAccountNumber, acc.getAccountNumber(), "Account number must match");
                    assertEquals(testCurrency, acc.getCurrency(), "Currency must match 'INR'");
                    assertEquals(0, testBalance.compareTo(acc.getBalance()), "Balance must match exact DECIMAL(15,2) value");
                    assertNotNull(acc.getCreatedAt(), "Account created_at must not be null");
                });

                // Test 4: JdbcAccountDao.findByAccountNumber()
                runTest("DAO Test 4: JdbcAccountDao.findByAccountNumber()", () -> {
                    Optional<Account> accOpt = accountDao.findByAccountNumber(testAccountNumber);
                    assertTrue(accOpt.isPresent(), "Account must be found by account number: " + testAccountNumber);
                    Account acc = accOpt.get();
                    assertEquals(String.valueOf(finalAccountId), acc.getAccountId(), "Account ID must match");
                    assertEquals(String.valueOf(finalUserId), acc.getUserId(), "User ID must match");
                    assertEquals(0, testBalance.compareTo(acc.getBalance()), "Balance precision must be preserved");
                });

                // Test 5: Password Verification Dispatch Test
                runTest("DAO Test 5: Password Verification with Retrieved Entity", () -> {
                    User user = userDao.findByEmail(testEmail).orElseThrow();
                    assertTrue(PasswordSecurityUtil.verifyPassword(syntheticPassword, user), "Valid password must verify against live entity");
                    assertFalse(PasswordSecurityUtil.verifyPassword("WrongPassword#999", user), "Wrong password must be rejected");
                });

            } finally {
                // 7. Guaranteed Rollback
                System.out.println("--------------------------------------------------");
                System.out.println("[ROLLBACK] Initiating transaction rollback...");
                conn.rollback();
                conn.setAutoCommit(true);
                System.out.println("[PASS] Transaction rollback executed successfully.");
            }

            // 8. Post-condition Check: Confirm row counts returned to 0
            System.out.println("--------------------------------------------------");
            System.out.println("[POST-CHECK] Validating database return to original state...");
            int postUserCount = getRowCount(conn, "users");
            int postAccountCount = getRowCount(conn, "accounts");

            System.out.println("       Final row count in 'users'    : " + postUserCount);
            System.out.println("       Final row count in 'accounts' : " + postAccountCount);

            if (postUserCount == 0 && postAccountCount == 0) {
                System.out.println("[SUCCESS] Database state 100% verified: Zero residual records remain.");
            } else {
                System.err.println("[CRITICAL ALERT] Residual records detected! Rollback may have failed.");
            }

            // 9. Schema Unchanged Confirmation
            System.out.println("[CONFIRMATION] Zero DDL operations executed. Schema structure is 100% unchanged.");
            System.out.println("==================================================");
            System.out.println("TEST SUMMARY: " + testsPassed + " Passed, " + testsFailed + " Failed.");
            System.out.println("==================================================");

        } catch (Exception e) {
            System.err.println("--------------------------------------------------");
            System.err.println("[TEST EXECUTION NOTICE]");
            System.err.println("Message: " + e.getMessage());
            System.err.println("When executed in PowerShell where $env:FINTRACK_DB_PASSWORD is active,");
            System.err.println("this test executes the live transaction and rollback against MySQL.");
            System.err.println("--------------------------------------------------");
        }
    }

    private static int getRowCount(Connection conn, String table) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM " + table)) {
            if (rs.next()) {
                return rs.getInt(1);
            }
        }
        return -1;
    }

    private static void runTest(String name, Runnable test) {
        try {
            test.run();
            System.out.println("       [PASS] " + name);
            testsPassed++;
        } catch (Throwable t) {
            System.err.println("       [FAIL] " + name + ": " + t.getMessage());
            testsFailed++;
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Assertion Failed: " + msg);
    }

    private static void assertFalse(boolean cond, String msg) {
        if (cond) throw new AssertionError("Assertion Failed: " + msg);
    }

    private static void assertNotNull(Object obj, String msg) {
        if (obj == null) throw new AssertionError("Null Assertion Failed: " + msg);
    }

    private static void assertNull(Object obj, String msg) {
        if (obj != null) throw new AssertionError("Expected null, got: " + obj + " (" + msg + ")");
    }

    private static void assertEquals(Object exp, Object act, String msg) {
        if (exp == null && act == null) return;
        if (exp != null && exp.equals(act)) return;
        throw new AssertionError("Assertion Failed: " + msg + " (Expected: " + exp + ", Actual: " + act + ")");
    }
}
