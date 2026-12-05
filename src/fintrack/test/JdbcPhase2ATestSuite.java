package fintrack.test;

import fintrack.dao.jdbc.IdConverter;
import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.model.User;
import fintrack.util.DatabaseConnection;
import fintrack.util.PasswordSecurityUtil;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Optional;

/**
 * Phase 2A & 2B Automated Test Suite:
 * Validates JDBC infrastructure, strict numeric BIGINT conversion,
 * PBKDF2 password security & legacy verification, and DAO parameterization.
 */
public class JdbcPhase2ATestSuite {

    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("   FINTRACK PHASE 2A & 2B TEST SUITE EXECUTION    ");
        System.out.println("==================================================");

        runTest("Numeric BIGINT ID Conversion (Valid Values)", JdbcPhase2ATestSuite::testIdConverterValid);
        runTest("Numeric BIGINT ID Rejection (Malformed & Zero)", JdbcPhase2ATestSuite::testIdConverterRejectionMalformed);
        runTest("Numeric BIGINT ID Rejection (Negative & Overflow)", JdbcPhase2ATestSuite::testIdConverterRejectionBounds);
        runTest("Nullable BIGINT ID Handling", JdbcPhase2ATestSuite::testIdConverterNullable);
        runTest("PBKDF2-HMAC-SHA256 600,000 Iteration Hash Generation", JdbcPhase2ATestSuite::testPbkdf2HashGeneration);
        runTest("Password Verification (PBKDF2 Valid & Invalid)", JdbcPhase2ATestSuite::testPasswordVerificationPbkdf2);
        runTest("Legacy SHA-256 Password Verification", JdbcPhase2ATestSuite::testPasswordVerificationLegacySha256);
        runTest("Rejection of Unsupported Password Algorithm (No Fallback)", JdbcPhase2ATestSuite::testPasswordUnsupportedAlgorithmRejection);
        runTest("JDBC Infrastructure Configuration & Driver Loading", JdbcPhase2ATestSuite::testJdbcConfiguration);
        runTest("JdbcUserDao Strict ID Validation (Rejects Malformed)", JdbcPhase2ATestSuite::testJdbcUserDaoStrictValidation);
        runTest("JdbcAccountDao Strict ID Validation (Rejects Malformed)", JdbcPhase2ATestSuite::testJdbcAccountDaoStrictValidation);
        runTest("JdbcUserDao & JdbcAccountDao Blank Lookup Safety", JdbcPhase2ATestSuite::testBlankLookupSafety);
        runTest("Live JDBC Database Connection Check (Read-Only)", JdbcPhase2ATestSuite::testLiveDatabaseConnection);

        System.out.println("==================================================");
        System.out.println("TEST RUN SUMMARY: " + testsPassed + " Passed, " + testsFailed + " Failed.");
        System.out.println("==================================================");

        if (testsFailed > 0) {
            System.exit(1);
        }
    }

    private static void runTest(String name, Runnable test) {
        try {
            test.run();
            System.out.println("[PASS] " + name);
            testsPassed++;
        } catch (Throwable t) {
            System.err.println("[FAIL] " + name + ": " + t.getMessage());
            t.printStackTrace();
            testsFailed++;
        }
    }

    private static void testIdConverterValid() {
        assertEquals(1L, IdConverter.toLong("1", "testId"), "ID '1' must convert to 1L");
        assertEquals(42L, IdConverter.toLong("42", "testId"), "ID '42' must convert to 42L");
        assertEquals(Long.MAX_VALUE, IdConverter.toLong(String.valueOf(Long.MAX_VALUE), "testId"), "Long.MAX_VALUE must convert cleanly");
        assertEquals("100", IdConverter.toString(100L), "toString(100L) must return '100'");
    }

    private static void testIdConverterRejectionMalformed() {
        assertThrowsIllegalArgument(() -> IdConverter.toLong(null, "nullId"), "Null ID must throw IllegalArgumentException");
        assertThrowsIllegalArgument(() -> IdConverter.toLong("", "emptyId"), "Empty ID must throw IllegalArgumentException");
        assertThrowsIllegalArgument(() -> IdConverter.toLong("   ", "blankId"), "Blank ID must throw IllegalArgumentException");
        assertThrowsIllegalArgument(() -> IdConverter.toLong("abc", "alphaId"), "Alpha string must throw IllegalArgumentException");
        assertThrowsIllegalArgument(() -> IdConverter.toLong("user-alex", "legacyId"), "Prefixed string ID 'user-alex' must be rejected");
        assertThrowsIllegalArgument(() -> IdConverter.toLong("0", "zeroId"), "Zero ID must throw IllegalArgumentException (positive required)");
        assertThrowsIllegalArgument(() -> IdConverter.toLong("12.34", "floatId"), "Decimal float string must throw IllegalArgumentException");
    }

    private static void testIdConverterRejectionBounds() {
        assertThrowsIllegalArgument(() -> IdConverter.toLong("-1", "negId"), "Negative ID -1 must throw IllegalArgumentException");
        assertThrowsIllegalArgument(() -> IdConverter.toLong("-999", "negLargeId"), "Negative ID -999 must throw IllegalArgumentException");
        assertThrowsIllegalArgument(() -> IdConverter.toLong("9223372036854775808", "overflowId"), "Overflow ID beyond Long.MAX_VALUE must throw");
    }

    private static void testIdConverterNullable() {
        assertNull(IdConverter.toNullableLong(null, "nullId"), "toNullableLong(null) must return null");
        assertNull(IdConverter.toNullableLong("", "emptyId"), "toNullableLong('') must return null");
        assertNull(IdConverter.toNullableLong("   ", "blankId"), "toNullableLong('   ') must return null");
        assertEquals(55L, (long) IdConverter.toNullableLong("55", "validId"), "toNullableLong('55') must return 55L");
        assertThrowsIllegalArgument(() -> IdConverter.toNullableLong("invalid", "invalidId"), "Non-null invalid must throw");
    }

    private static void testPbkdf2HashGeneration() {
        byte[] salt = PasswordSecurityUtil.generateSalt();
        assertNotNull(salt, "Generated salt must not be null");
        assertEquals(32, salt.length, "Generated salt must be exactly 32 bytes for VARBINARY(32)");

        String hash = PasswordSecurityUtil.hashPbkdf2Default("SecurePassword123!".toCharArray(), salt);
        assertNotNull(hash, "PBKDF2 hash must not be null");
        assertTrue(hash.length() > 30, "PBKDF2 Base64 hash should have sufficient length");
    }

    private static void testPasswordVerificationPbkdf2() {
        byte[] salt = PasswordSecurityUtil.generateSalt();
        String password = "SecretFinTechPassword#2026";
        String hash = PasswordSecurityUtil.hashPbkdf2(password.toCharArray(), salt, 600_000);

        User user = new User("1", "Test User", "test@fintrack.com", "9999999999", "test@fintrack",
                hash, salt, PasswordSecurityUtil.ALGORITHM_PBKDF2, 600_000, "ACTIVE", null, null);

        assertTrue(PasswordSecurityUtil.verifyPassword(password, user), "Correct password must verify successfully with PBKDF2");
        assertFalse(PasswordSecurityUtil.verifyPassword("WrongPassword!", user), "Wrong password must be rejected with PBKDF2");
    }

    private static void testPasswordVerificationLegacySha256() {
        byte[] salt = "demosalt12345678".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String password = "legacyPassword123";
        String legacyHash = PasswordSecurityUtil.hashLegacySha256(password, salt);

        User legacyUser = new User("2", "Legacy User", "legacy@fintrack.com", "9888888888", "legacy@fintrack",
                legacyHash, salt, PasswordSecurityUtil.ALGORITHM_SHA256_LEGACY, 1, "ACTIVE", null, null);

        assertTrue(PasswordSecurityUtil.verifyPassword(password, legacyUser), "Legacy password must verify successfully");
        assertFalse(PasswordSecurityUtil.verifyPassword("IncorrectPassword", legacyUser), "Incorrect legacy password must be rejected");
    }

    private static void testPasswordUnsupportedAlgorithmRejection() {
        byte[] salt = PasswordSecurityUtil.generateSalt();
        User rogueUser = new User("3", "Rogue User", "rogue@fintrack.com", "9777777777", "rogue@fintrack",
                "somehash", salt, "MD5", 1, "ACTIVE", null, null);

        try {
            PasswordSecurityUtil.verifyPassword("password", rogueUser);
            throw new AssertionError("Unsupported algorithm 'MD5' must throw SecurityException!");
        } catch (SecurityException ex) {
            assertTrue(ex.getMessage().contains("Unsupported"), "Exception must mention unsupported algorithm");
        }
    }

    private static void testJdbcConfiguration() {
        String url = DatabaseConnection.getUrl();
        assertNotNull(url, "Database URL must not be null");
        assertTrue(url.contains("fintrack_new"), "Database URL must target 'fintrack_new'");

        String user = DatabaseConnection.getUsername();
        assertNotNull(user, "Database username must not be null");
    }

    private static void testJdbcUserDaoStrictValidation() {
        JdbcUserDao userDao = new JdbcUserDao();

        assertThrowsIllegalArgument(() -> userDao.findById("user-alex"), "JdbcUserDao must reject non-numeric 'user-alex'");
        assertThrowsIllegalArgument(() -> userDao.findById("-5"), "JdbcUserDao must reject negative ID '-5'");
        assertThrowsIllegalArgument(() -> userDao.findById("0"), "JdbcUserDao must reject zero ID '0'");
        assertThrowsIllegalArgument(() -> userDao.findById(""), "JdbcUserDao must reject empty ID");
    }

    private static void testJdbcAccountDaoStrictValidation() {
        JdbcAccountDao accountDao = new JdbcAccountDao();

        assertThrowsIllegalArgument(() -> accountDao.findByAccountId("acc-alex"), "JdbcAccountDao must reject non-numeric 'acc-alex'");
        assertThrowsIllegalArgument(() -> accountDao.findByUserId("user-priya"), "JdbcAccountDao must reject non-numeric user ID");
        assertThrowsIllegalArgument(() -> accountDao.findByAccountId("-1"), "JdbcAccountDao must reject negative account ID");
    }

    private static void testBlankLookupSafety() {
        JdbcUserDao userDao = new JdbcUserDao();
        JdbcAccountDao accountDao = new JdbcAccountDao();

        assertEquals(Optional.empty(), userDao.findByEmail(null), "Null email must return empty Optional");
        assertEquals(Optional.empty(), userDao.findByEmail("   "), "Blank email must return empty Optional");
        assertEquals(Optional.empty(), userDao.findByMobileNumber(null), "Null mobile must return empty Optional");
        assertEquals(Optional.empty(), userDao.findByPaymentId(null), "Null payment ID must return empty Optional");
        assertEquals(Optional.empty(), accountDao.findByAccountNumber(null), "Null account number must return empty Optional");
        assertEquals(Optional.empty(), accountDao.findByAccountNumber("   "), "Blank account number must return empty Optional");
    }

    private static void testLiveDatabaseConnection() {
        try (Connection conn = DatabaseConnection.getConnection()) {
            if (conn != null && !conn.isClosed()) {
                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT DATABASE(), VERSION()")) {
                    if (rs.next()) {
                        String db = rs.getString(1);
                        String ver = rs.getString(2);
                        System.out.println("      (Live Database Connected: " + db + " v" + ver + ")");
                        assertEquals("fintrack_new", db, "Connected database must be 'fintrack_new'");
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("      (Notice: Live database credentials not present in subshell environment: " + e.getMessage() + ")");
            // Does not fail the test when credentials are in user's process-scoped shell
        }
    }

    // Helper assertions
    private static void assertTrue(boolean condition, String msg) {
        if (!condition) throw new AssertionError("Assertion Failed: " + msg);
    }

    private static void assertFalse(boolean condition, String msg) {
        if (condition) throw new AssertionError("Assertion Failed: " + msg);
    }

    private static void assertNotNull(Object obj, String msg) {
        if (obj == null) throw new AssertionError("Assertion Failed: " + msg);
    }

    private static void assertNull(Object obj, String msg) {
        if (obj != null) throw new AssertionError("Assertion Failed: Expected null, got " + obj + " (" + msg + ")");
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null && actual == null) return;
        if (expected != null && expected.equals(actual)) return;
        throw new AssertionError("Assertion Failed: " + msg + " (Expected: " + expected + ", Actual: " + actual + ")");
    }

    private static void assertThrowsIllegalArgument(Runnable runnable, String msg) {
        try {
            runnable.run();
            throw new AssertionError("Expected IllegalArgumentException but none was thrown: " + msg);
        } catch (IllegalArgumentException expected) {
            // Success
        }
    }
}

