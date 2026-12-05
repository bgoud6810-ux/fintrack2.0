
package fintrack.test;

import fintrack.dao.jdbc.ConnectionSupplier;
import fintrack.dao.jdbc.JdbcSessionDao;
import fintrack.dao.jdbc.JdbcSecurityEventDao;
import fintrack.dao.jdbc.JdbcVerificationGrantDao;
import fintrack.dao.jdbc.JdbcSecurityStateDao;

import fintrack.model.AuthSession;
import fintrack.model.SecurityEvent;
import fintrack.model.VerificationGrant;
import fintrack.model.SecurityState;

import fintrack.util.DatabaseConnection;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.UUID;

public class ControlledLivePhase2DTest {

    private static int passed = 0;
    private static int failed = 0;

    @FunctionalInterface
    private interface TestAction {
        void execute() throws Exception;
    }

    public static void main(String[] args) {

        String suffix = UUID.randomUUID().toString().replace("-", "");

        String email = "p2d." + suffix + "@fintrack.test";
        String sessionHash = suffix + suffix;
        String grantHash = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        String expiredGrantHash = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");

        long userId = -1;

        final String[] sessionIdRef = {null};
        final String[] grantIdRef = {null};
        final String[] expiredGrantIdRef = {null};

        System.out.println("==================================================");
        System.out.println(" FINTRACK PHASE 2D - CONTROLLED LIVE JDBC TEST");
        System.out.println(" Database: fintrack_new");
        System.out.println(" Mode: Transaction / Guaranteed Rollback");
        System.out.println("==================================================");

        try (Connection conn = DatabaseConnection.getConnection()) {

            // 1. Verify database.
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT DATABASE(), VERSION()")) {

                if (!rs.next()) {
                    throw new SQLException("Could not identify database.");
                }

                String database = rs.getString(1);

                System.out.println("[INFO] Database: " + database);
                System.out.println("[INFO] MySQL: " + rs.getString(2));

                assertEquals("fintrack_new", database,
                        "Test must run against fintrack_new");
            }

            // 2. Begin isolated transaction.
            conn.setAutoCommit(false);

            System.out.println("[PASS] Auto-commit disabled.");

            // Prevent DAO methods from closing or committing
            // the shared connection.
            Connection sharedProxy = (Connection) Proxy.newProxyInstance(
                    ControlledLivePhase2DTest.class.getClassLoader(),
                    new Class<?>[]{Connection.class},
                    (proxy, method, args1) -> {

                        String methodName = method.getName();

                        if ("close".equals(methodName)) {
                            return null;
                        }

                        if ("commit".equals(methodName)) {
                            throw new UnsupportedOperationException(
                                    "DAO commit blocked during rollback test.");
                        }

                        try {
                            return method.invoke(conn, args1);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    }
            );

            ConnectionSupplier supplier = () -> sharedProxy;

            JdbcSessionDao sessionDao = new JdbcSessionDao(supplier);
            JdbcSecurityEventDao eventDao = new JdbcSecurityEventDao(supplier);
            JdbcVerificationGrantDao grantDao =
                    new JdbcVerificationGrantDao(supplier);
            JdbcSecurityStateDao stateDao =
                    new JdbcSecurityStateDao(supplier);

            try {

                // 3. Verify unique test identifier.
                assertCountZero(conn, "users", "email", email);

                System.out.println("[PASS] Unique test email verified.");

                // 4. Insert temporary user.
                userId = insertSyntheticUser(conn, email);

                final String uid = String.valueOf(userId);

                System.out.println("[PASS] Temporary test user created.");

                // 5. SESSION DAO TESTS.

                AuthSession session = new AuthSession(
                        uid,
                        sessionHash,
                        "Phase 2D Controlled Test Device",
                        LocalDateTime.now().plusHours(2)
                );

                sessionDao.save(session);

                AuthSession savedSession = sessionDao
                        .findByTokenHash(sessionHash)
                        .orElseThrow(() ->
                                new AssertionError("Saved session not found."));

                final String sid = savedSession.getSessionId();
                sessionIdRef[0] = sid;

                runTest("Session: Save and retrieve by token hash", () -> {
                    assertTrue(sid != null && !sid.isEmpty(),
                            "Generated session ID must exist.");

                    assertEquals(uid, savedSession.getUserId(),
                            "Session user ID");

                    assertEquals(sessionHash,
                            savedSession.getSessionTokenHash(),
                            "Session token hash");
                });

                runTest("Session: Retrieve by ID", () -> {
                    AuthSession found = sessionDao.findById(sid)
                            .orElseThrow();

                    assertEquals(uid, found.getUserId(),
                            "Retrieved session user ID");
                });

                runTest("Session: Retrieve by user ID", () -> {
                    boolean found = sessionDao.findByUserId(uid)
                            .stream()
                            .anyMatch(s -> sid.equals(s.getSessionId()));

                    assertTrue(found,
                            "Session must appear in user session list.");
                });

                savedSession.setDeviceLabel("Updated Phase 2D Test Device");
                savedSession.setLastActivity(LocalDateTime.now());
                sessionDao.update(savedSession);

                runTest("Session: Update device and activity", () -> {
                    AuthSession updated = sessionDao
                            .findById(sid).orElseThrow();

                    assertEquals("Updated Phase 2D Test Device",
                            updated.getDeviceLabel(),
                            "Updated device label");

                    assertTrue(updated.getLastActivity() != null,
                            "Last activity must be stored.");
                });

                // 6. SECURITY EVENT DAO TESTS.

                SecurityEvent event = new SecurityEvent(
                        uid,
                        sid,
                        null,
                        "PHASE_2D_PASSWORD_VERIFICATION",
                        SecurityEvent.VerificationStatus.SUCCESS,
                        null,
                        "{\"source\":\"controlled-test\"}"
                );

                eventDao.save(event);

                runTest("Security event: Save and retrieve", () -> {
                    boolean found = eventDao.findByUserId(uid)
                            .stream()
                            .anyMatch(e ->
                                    "PHASE_2D_PASSWORD_VERIFICATION"
                                            .equals(e.getActionType()));

                    assertTrue(found,
                            "Security event must be present.");
                });

                runTest("Security event: Validate stored fields", () -> {
                    SecurityEvent saved = eventDao.findByUserId(uid)
                            .stream()
                            .filter(e ->
                                    "PHASE_2D_PASSWORD_VERIFICATION"
                                            .equals(e.getActionType()))
                            .findFirst()
                            .orElseThrow();

                    assertEquals("SUCCESS",
                            saved.getVerificationStatus(),
                            "Verification status");

                    assertEquals(sid, saved.getSessionId(),
                            "Security event session ID");

                    assertTrue(saved.getEventDetails() != null,
                            "Event JSON details must be stored.");
                });

                // 7. VERIFICATION GRANT DAO TESTS.

                VerificationGrant grant = new VerificationGrant(
                        sid,
                        uid,
                        grantHash,
                        "SEND_MONEY",
                        LocalDateTime.now().plusMinutes(5)
                );

                grantDao.save(grant);

                VerificationGrant savedGrant = grantDao
                        .findByTokenHash(grantHash)
                        .orElseThrow(() ->
                                new AssertionError("Grant was not saved."));

                grantIdRef[0] = savedGrant.getGrantId();
System.out.println("[DEBUG] Java current time: " + LocalDateTime.now());
System.out.println("[DEBUG] Saved grant expiry: " + savedGrant.getExpiresAt());
System.out.println("[DEBUG] Grant valid in Java: " + savedGrant.isValid());
System.out.println("[DEBUG] Recipient account: " + savedGrant.getRecipientAccountId());
System.out.println("[DEBUG] Payment request: " + savedGrant.getPaymentRequestId());
System.out.println("[DEBUG] Amount: " + savedGrant.getAmount());
System.out.println("[DEBUG] Resource reference: " + savedGrant.getResourceReference());

                runTest("Grant: Save and retrieve", () -> {
                    assertTrue(grantIdRef[0] != null,
                            "Grant ID must exist.");

                    assertEquals(uid, savedGrant.getUserId(),
                            "Grant user ID");

                    assertEquals(sid, savedGrant.getSessionId(),
                            "Grant session ID");

                    assertEquals("SEND_MONEY",
                            savedGrant.getActionType(),
                            "Grant action type");
                });

                runTest("Grant: Reject incorrect action context", () -> {
                    boolean consumed = grantDao.consumeGrant(
                            grantIdRef[0],
                            uid,
                            sid,
                            "WITHDRAW",
                            null,
                            null,
                            null,
                            null
                    );

                    assertTrue(!consumed,
                            "Grant must reject incorrect action.");
                });

                runTest("Grant: Consume with correct context", () -> {
                    boolean consumed = grantDao.consumeGrant(
                            grantIdRef[0],
                            uid,
                            sid,
                            "SEND_MONEY",
                            null,
                            null,
                            null,
                            null
                    );

                    assertTrue(consumed,
                            "Valid grant must be consumed.");
                });

                runTest("Grant: Reject replay", () -> {
                    boolean consumedAgain = grantDao.consumeGrant(
                            grantIdRef[0],
                            uid,
                            sid,
                            "SEND_MONEY",
                            null,
                            null,
                            null,
                            null
                    );

                    assertTrue(!consumedAgain,
                            "Consumed grant must not be reusable.");
                });

                // 8. EXPIRED GRANT TEST.

                VerificationGrant expiredGrant = new VerificationGrant(
                        sid,
                        uid,
                        expiredGrantHash,
                        "WITHDRAW",
                        LocalDateTime.now().minusMinutes(5)
                );

                grantDao.save(expiredGrant);

                VerificationGrant savedExpiredGrant = grantDao
                        .findByTokenHash(expiredGrantHash)
                        .orElseThrow();

                expiredGrantIdRef[0] = savedExpiredGrant.getGrantId();

                runTest("Grant: Reject expired grant", () -> {
                    boolean consumed = grantDao.consumeGrant(
                            expiredGrantIdRef[0],
                            uid,
                            sid,
                            "WITHDRAW",
                            null,
                            null,
                            null,
                            null
                    );

                    assertTrue(!consumed,
                            "Expired grant must not be consumed.");
                });

                // 9. SECURITY STATE DAO TESTS.

                stateDao.recordFailedAttempt(uid);

                runTest("Security state: First failed attempt", () -> {
                    SecurityState state = stateDao.findByUserId(uid)
                            .orElseThrow();

                    assertEquals(1, state.getFailedAttempts(),
                            "First failed attempt count");
                });

                stateDao.recordFailedAttempt(uid);

                runTest("Security state: Second failed attempt", () -> {
                    SecurityState state = stateDao.findByUserId(uid)
                            .orElseThrow();

                    assertEquals(2, state.getFailedAttempts(),
                            "Second failed attempt count");
                });

                stateDao.recordFailedAttempt(uid);

                runTest("Security state: Third attempt locks account", () -> {
                    SecurityState state = stateDao.findByUserId(uid)
                            .orElseThrow();

                    assertEquals(3, state.getFailedAttempts(),
                            "Third failed attempt count");

                    assertTrue(state.getLockedUntil() != null,
                            "Account must have a lock expiry.");
                });

                stateDao.resetFailedAttempts(uid);

                runTest("Security state: Successful verification resets lock",
                        () -> {
                    SecurityState state = stateDao.findByUserId(uid)
                            .orElseThrow();

                    assertEquals(0, state.getFailedAttempts(),
                            "Failed attempts after reset");

                    assertEquals(null, state.getLockedUntil(),
                            "Lock expiry after reset");

                    assertTrue(state.getLastSuccessfulAuth() != null,
                            "Successful authentication timestamp");
                });

                stateDao.recordFailedAttempt(uid);
                stateDao.recordFailedAttempt(uid);
                stateDao.recordFailedAttempt(uid);

                stateDao.unlockUser(uid);

                runTest("Security state: Manual unlock", () -> {
                    SecurityState state = stateDao.findByUserId(uid)
                            .orElseThrow();

                    assertEquals(0, state.getFailedAttempts(),
                            "Failed attempts after manual unlock");

                    assertEquals(null, state.getLockedUntil(),
                            "Lock after manual unlock");
                });

                // 10. Revoke session only after grant tests.
                sessionDao.revoke(sid);

                runTest("Session: Revoke session", () -> {
                    AuthSession revoked = sessionDao.findById(sid)
                            .orElseThrow();

                    assertTrue(revoked.getRevokedAt() != null,
                            "Session must have a revocation timestamp.");
                });

            } finally {

                // 11. Guaranteed rollback.
                System.out.println("--------------------------------------------------");
                System.out.println("[ROLLBACK] Rolling back test records...");

                conn.rollback();
                conn.setAutoCommit(true);

                System.out.println("[PASS] Transaction rollback completed.");
            }

            // 12. Verify rollback.
            System.out.println("--------------------------------------------------");
            System.out.println("[POST-CHECK] Verifying rollback...");

            assertCountZero(conn, "users", "email", email);

            if (sessionIdRef[0] != null) {
                assertCountZero(conn, "auth_sessions",
                        "session_id", sessionIdRef[0]);
            }

            if (grantHash != null) {
                assertCountZero(conn, "verification_grants",
                        "grant_token_hash", grantHash);
            }

            assertCountZero(conn, "verification_grants",
                    "grant_token_hash", expiredGrantHash);

            if (userId != -1) {
                assertCountZero(conn, "security_events",
                        "user_id", String.valueOf(userId));

                assertCountZero(conn, "security_state",
                        "user_id", String.valueOf(userId));
            }

            System.out.println("[PASS] Test records were rolled back.");
            System.out.println("[INFO] No DDL or COMMIT operation was performed.");

        } catch (Throwable e) {
            failed++;

            System.err.println("[CRITICAL] Test execution error: "
                    + e.getMessage());

            e.printStackTrace(System.err);
        }

        System.out.println("==================================================");
        System.out.println(" PHASE 2D TEST SUMMARY");
        System.out.println(" Passed: " + passed);
        System.out.println(" Failed: " + failed);
        System.out.println("==================================================");
    }

    private static long insertSyntheticUser(
            Connection conn, String email) throws SQLException {

        String sql =
                "INSERT INTO users " +
                "(full_name, email, phone, password_hash, password_salt, " +
                "password_algorithm, password_iterations, account_status, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (PreparedStatement ps = conn.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, "FinTrack Phase 2D Test");
            ps.setString(2, email);
            ps.setNull(3, Types.VARCHAR);
            ps.setString(4, "CONTROLLED_TEST_ONLY_NOT_A_REAL_HASH");
            ps.setBytes(5, new byte[32]);
            ps.setString(6, "TEST_ONLY");
            ps.setInt(7, 1);
            ps.setString(8, "ACTIVE");
            ps.setTimestamp(9,
                    Timestamp.valueOf(LocalDateTime.now()));

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        }

        throw new SQLException("User generated ID was not returned.");
    }

    private static void assertCountZero(
            Connection conn,
            String table,
            String column,
            String value) throws SQLException {

        String sql = "SELECT COUNT(*) FROM " + table
                + " WHERE " + column + " = ?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, value);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    assertEquals(0, rs.getInt(1),
                            "Residual test record in " + table);
                }
            }
        }
    }

    private static void runTest(
            String name, TestAction action) {

        try {
            action.execute();
            passed++;

            System.out.println("[PASS] " + name);

        } catch (Throwable e) {
            failed++;

            System.err.println("[FAIL] " + name
                    + ": " + e.getMessage());
        }
    }

    private static void assertTrue(
            boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEquals(
            Object expected, Object actual, String message) {

        if (expected == null ? actual == null : expected.equals(actual)) {
            return;
        }

        throw new AssertionError(
                message + " | Expected: " + expected
                        + " | Actual: " + actual);
    }
}
