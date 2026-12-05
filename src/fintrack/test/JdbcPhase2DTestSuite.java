package fintrack.test;

import fintrack.dao.InMemoryDataStore;
import fintrack.dao.SecurityStateDao;
import fintrack.dao.VerificationGrantDao;
import fintrack.dao.jdbc.*;
import fintrack.model.*;
import fintrack.util.JsonValidator;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Comprehensive Unit and Mock JDBC Test Suite for Phase 2D: Security & Session Layer.
 * Tests:
 * 1. CHAR(64) SHA-256 token hash validation (sessions & grants).
 * 2. SecurityEvent ENUM verification_status (SUCCESS, FAILED, CANCELLED, LOCKED) and validation.
 * 3. RFC 8259 compliant JSON validation (objects, arrays, primitives, malformed rejection).
 * 4. Nullable foreign keys handling in security_events & verification_grants.
 * 5. Atomic verification grant consumption with MySQL null-safe equality (<=>) requiring exactly 1 row.
 * 6. Concurrency-safe security state failed attempts, 3-attempt lockout, and 5-minute duration.
 * 7. Successful authentication reset with last_successful_auth update.
 * 8. Mock JDBC DAO execution for all 4 Phase 2D tables: auth_sessions, security_events, verification_grants, security_state.
 */
public class JdbcPhase2DTestSuite {

    private static int testsPassed = 0;
    private static int testsFailed = 0;

    // Standard valid 64-character SHA-256 hex string for testing
    private static final String VALID_HASH_64_A = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
    private static final String VALID_HASH_64_B = "a591a6d40bf420404a011733cfb7b190d62c65bf0bcda32b57b277d9ad9f146e";

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK PHASE 2D SECURITY & SESSION TEST SUITE ");
        System.out.println("  Scope: auth_sessions, security_events,          ");
        System.out.println("         verification_grants, security_state      ");
        System.out.println("  Execution Mode: Mock JDBC & Unit Verification   ");
        System.out.println("==================================================");

        // Group 1: Token Hash & Model Validation
        runTest("Test 01: CHAR(64) Session Token Hash Validation", JdbcPhase2DTestSuite::testSessionTokenHashValidation);
        runTest("Test 02: CHAR(64) Verification Grant Token Hash Validation", JdbcPhase2DTestSuite::testGrantTokenHashValidation);
        runTest("Test 03: SecurityEvent ENUM verification_status Validation", JdbcPhase2DTestSuite::testSecurityEventEnumValidation);
        runTest("Test 04: RFC 8259 Recursive-Descent JSON Validator", JdbcPhase2DTestSuite::testJsonValidatorRFC8259);

        // Group 2: Mock JDBC Session DAO
        runTest("Test 05: Mock JdbcSessionDao - Save and Query Mapping", JdbcPhase2DTestSuite::testMockJdbcSessionDao);
        runTest("Test 06: Mock JdbcSessionDao - Touch and Revoke Lifecycle", JdbcPhase2DTestSuite::testMockJdbcSessionLifecycle);

        // Group 3: Mock JDBC Security Event DAO
        runTest("Test 07: Mock JdbcSecurityEventDao - Save and Nullable Foreign Keys", JdbcPhase2DTestSuite::testMockJdbcSecurityEventDao);
        runTest("Test 08: Mock JdbcSecurityEventDao - JSON Column Handling", JdbcPhase2DTestSuite::testMockJdbcSecurityEventJson);

        // Group 4: Verification Grant DAO & Atomic Consumption
        runTest("Test 09: Mock JdbcVerificationGrantDao - Save and Query Mapping", JdbcPhase2DTestSuite::testMockJdbcGrantDao);
        runTest("Test 10: Atomic Grant Consumption - Success Case (<=> matching)", JdbcPhase2DTestSuite::testAtomicGrantConsumptionSuccess);
        runTest("Test 11: Atomic Grant Consumption - Replay Rejection (Double Spend)", JdbcPhase2DTestSuite::testAtomicGrantConsumptionReplayRejection);
        runTest("Test 12: Atomic Grant Consumption - Context Mismatch Rejection", JdbcPhase2DTestSuite::testAtomicGrantConsumptionContextMismatch);
        runTest("Test 13: Atomic Grant Consumption - Expiration Rejection", JdbcPhase2DTestSuite::testAtomicGrantConsumptionExpired);

        // Group 5: Security State & Lockout Management
        runTest("Test 14: SecurityState Model - Lockout Calculation", JdbcPhase2DTestSuite::testSecurityStateModel);
        runTest("Test 15: Mock JdbcSecurityStateDao - Query and Mapping", JdbcPhase2DTestSuite::testMockJdbcSecurityStateDao);
        runTest("Test 16: Concurrency-Safe 3-Attempt Lockout & 5-Minute Duration", JdbcPhase2DTestSuite::testLockoutBehavior);
        runTest("Test 17: Successful Authentication Reset & last_successful_auth", JdbcPhase2DTestSuite::testAuthSuccessReset);

        // Group 6: In-Memory DataStore Backward Compatibility
        runTest("Test 18: InMemoryDataStore Integration for Phase 2D DAOs", JdbcPhase2DTestSuite::testInMemoryDataStorePhase2D);

        System.out.println("==================================================");
        System.out.println("PHASE 2D TEST SUITE SUMMARY: " + testsPassed + " Passed, " + testsFailed + " Failed.");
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

    // --- TEST IMPLEMENTATIONS ---

    private static void testSessionTokenHashValidation() {
        assertTrue(AuthSession.isValidTokenHash(VALID_HASH_64_A), "64-char hex hash A must be valid");
        assertTrue(AuthSession.isValidTokenHash(VALID_HASH_64_B), "64-char hex hash B must be valid");

        // Reject invalid hashes
        assertFalse(AuthSession.isValidTokenHash(null), "Null token hash must be rejected");
        assertFalse(AuthSession.isValidTokenHash(""), "Empty token hash must be rejected");
        assertFalse(AuthSession.isValidTokenHash("short-hash"), "Short token hash must be rejected");
        assertFalse(AuthSession.isValidTokenHash("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b85"), "63-char hash must be rejected");
        assertFalse(AuthSession.isValidTokenHash(VALID_HASH_64_A + "0"), "65-char hash must be rejected");
        assertFalse(AuthSession.isValidTokenHash("g" + VALID_HASH_64_A.substring(1)), "Non-hex characters must be rejected");

        // DAO-level enforcement
        MockEnvironment env = new MockEnvironment();
        JdbcSessionDao sessionDao = new JdbcSessionDao(env.getSupplier());
        try {
            sessionDao.save(new AuthSession("101", "invalid-short-hash", "Device", LocalDateTime.now().plusDays(1)));
            throw new AssertionError("Should have rejected invalid session token hash");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("64 hexadecimal characters"), "Error message must indicate CHAR(64) requirement");
        }
    }

    private static void testGrantTokenHashValidation() {
        assertTrue(VerificationGrant.isValidTokenHash(VALID_HASH_64_A), "64-char hex hash A must be valid");
        assertTrue(VerificationGrant.isValidTokenHash(VALID_HASH_64_B), "64-char hex hash B must be valid");

        assertFalse(VerificationGrant.isValidTokenHash(null), "Null token hash must be rejected");
        assertFalse(VerificationGrant.isValidTokenHash("token-demo-short"), "Short token hash must be rejected");

        // DAO-level enforcement
        MockEnvironment env = new MockEnvironment();
        JdbcVerificationGrantDao grantDao = new JdbcVerificationGrantDao(env.getSupplier());
        try {
            grantDao.save(new VerificationGrant("1", "101", "invalid-grant-hash", "TRANSFER", LocalDateTime.now().plusMinutes(5)));
            throw new AssertionError("Should have rejected invalid grant token hash");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("64 hexadecimal characters"), "Error message must indicate CHAR(64) requirement");
        }
    }

    private static void testSecurityEventEnumValidation() {
        assertTrue(SecurityEvent.isValidVerificationStatus("SUCCESS"), "SUCCESS must be valid enum");
        assertTrue(SecurityEvent.isValidVerificationStatus("FAILED"), "FAILED must be valid enum");
        assertTrue(SecurityEvent.isValidVerificationStatus("CANCELLED"), "CANCELLED must be valid enum");
        assertTrue(SecurityEvent.isValidVerificationStatus("LOCKED"), "LOCKED must be valid enum");

        assertFalse(SecurityEvent.isValidVerificationStatus("PENDING"), "PENDING must be rejected");
        assertFalse(SecurityEvent.isValidVerificationStatus("UNKNOWN"), "UNKNOWN must be rejected");
        assertFalse(SecurityEvent.isValidVerificationStatus(null), "Null enum must be rejected");

        // DAO-level enforcement
        MockEnvironment env = new MockEnvironment();
        JdbcSecurityEventDao eventDao = new JdbcSecurityEventDao(env.getSupplier());
        try {
            SecurityEvent invalidEvent = new SecurityEvent("101", "LOGIN", "INVALID_STATUS", null, null);
            eventDao.save(invalidEvent);
            throw new AssertionError("Should have rejected invalid ENUM verification_status");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Invalid verification_status"), "Exception must mention verification_status");
        }
    }

    private static void testJsonValidatorRFC8259() {
        // Valid JSON objects
        assertTrue(JsonValidator.isValid("{\"ip\":\"127.0.0.1\",\"browser\":\"Chrome\"}"), "JSON object must be valid");
        assertTrue(JsonValidator.isValid("{}"), "Empty JSON object must be valid");

        // Valid JSON arrays
        assertTrue(JsonValidator.isValid("[1, 2, 3, 4]"), "JSON array must be valid");
        assertTrue(JsonValidator.isValid("[]"), "Empty JSON array must be valid");
        assertTrue(JsonValidator.isValid("[{\"nested\": true}, 123.45, null]"), "Complex JSON array must be valid");

        // Valid JSON primitives (RFC 8259 allows any JSON value at root)
        assertTrue(JsonValidator.isValid("\"hello world\""), "JSON string must be valid");
        assertTrue(JsonValidator.isValid("12345"), "JSON number must be valid");
        assertTrue(JsonValidator.isValid("-42.58e+2"), "JSON float/exponent must be valid");
        assertTrue(JsonValidator.isValid("true"), "JSON boolean true must be valid");
        assertTrue(JsonValidator.isValid("false"), "JSON boolean false must be valid");
        assertTrue(JsonValidator.isValid("null"), "JSON null literal must be valid");

        // Invalid JSON rejection
        assertFalse(JsonValidator.isValid(null), "Null must be invalid");
        assertFalse(JsonValidator.isValid(""), "Empty string must be invalid");
        assertFalse(JsonValidator.isValid("   "), "Whitespace must be invalid");
        assertFalse(JsonValidator.isValid("{\"key\": unquoted}"), "Unquoted string must be rejected");
        assertFalse(JsonValidator.isValid("{\"key\": 123"), "Unclosed object must be rejected");
        assertFalse(JsonValidator.isValid("[1, 2, 3,]"), "Trailing comma in array must be rejected");
        assertFalse(JsonValidator.isValid("{\"key\": 123,}"), "Trailing comma in object must be rejected");
        assertFalse(JsonValidator.isValid("{'single_quotes': true}"), "Single quotes must be rejected");
        assertFalse(JsonValidator.isValid("{\"key\": 123} trailing_text"), "Extraneous text after JSON must be rejected");
    }

    private static void testMockJdbcSessionDao() {
        Map<String, Object> sessionRow = new HashMap<>();
        sessionRow.put("session_id", 1001L);
        sessionRow.put("user_id", 2001L);
        sessionRow.put("session_token_hash", VALID_HASH_64_A);
        sessionRow.put("device_label", "Pixel 8 Pro (Chrome Mobile)");
        sessionRow.put("created_at", Timestamp.valueOf(LocalDateTime.now().minusHours(2)));
        sessionRow.put("last_activity", Timestamp.valueOf(LocalDateTime.now().minusMinutes(5)));
        sessionRow.put("expires_at", Timestamp.valueOf(LocalDateTime.now().plusHours(22)));
        sessionRow.put("revoked_at", null);

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(sessionRow));
        JdbcSessionDao dao = new JdbcSessionDao(env.getSupplier());

        Optional<AuthSession> byId = dao.findById("1001");
        assertTrue(byId.isPresent(), "Session must be found by ID");
        AuthSession session = byId.get();
        assertEquals("1001", session.getSessionId(), "Session ID must match");
        assertEquals("2001", session.getUserId(), "User ID must match");
        assertEquals(VALID_HASH_64_A, session.getSessionTokenHash(), "Token hash must match");
        assertEquals("Pixel 8 Pro (Chrome Mobile)", session.getDeviceLabel(), "Device label must match");
        assertTrue(session.isValid(), "Session must be valid");

        Optional<AuthSession> byHash = dao.findByTokenHash(VALID_HASH_64_A);
        assertTrue(byHash.isPresent(), "Session must be found by token hash");
    }

    private static void testMockJdbcSessionLifecycle() {
        MockEnvironment env = new MockEnvironment();
        JdbcSessionDao dao = new JdbcSessionDao(env.getSupplier());

        AuthSession session = new AuthSession("1001", "2001", VALID_HASH_64_A, "Desktop",
                LocalDateTime.now().minusHours(1), LocalDateTime.now(), LocalDateTime.now().plusHours(23), null);

        // Update / touch
        session.touch();
        dao.update(session);
        assertEquals(1, env.getExecutedStatements().size(), "One update statement should have executed");
        assertTrue(env.getExecutedStatements().get(0).contains("UPDATE auth_sessions"), "Should be update statement");

        // Revoke
        dao.revoke("1001");
        assertEquals(2, env.getExecutedStatements().size(), "Two statements should have executed");
        assertTrue(env.getExecutedStatements().get(1).contains("revoked_at = CURRENT_TIMESTAMP"), "Should revoke session");
    }

    private static void testMockJdbcSecurityEventDao() {
        Map<String, Object> eventRow = new HashMap<>();
        eventRow.put("event_id", 5001L);
        eventRow.put("user_id", 2001L);
        eventRow.put("session_id", 1001L);
        eventRow.put("transaction_id", null); // Nullable FK test
        eventRow.put("action_type", "LOGIN_PASSWORD_VERIFICATION");
        eventRow.put("verification_status", "SUCCESS");
        eventRow.put("reason_code", "AUTH_PBKDF2_MATCH");
        eventRow.put("event_details", "{\"ip\":\"192.168.1.100\",\"mfa\":false}");
        eventRow.put("event_time", Timestamp.valueOf(LocalDateTime.now()));

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(eventRow));
        JdbcSecurityEventDao dao = new JdbcSecurityEventDao(env.getSupplier());

        Optional<SecurityEvent> eventOpt = dao.findById("5001");
        assertTrue(eventOpt.isPresent(), "SecurityEvent must be retrieved by ID");
        SecurityEvent ev = eventOpt.get();
        assertEquals("5001", ev.getEventId(), "Event ID must match");
        assertEquals("2001", ev.getUserId(), "User ID must match");
        assertEquals("1001", ev.getSessionId(), "Session ID must match");
        assertEquals(null, ev.getTransactionId(), "Transaction ID must be null");
        assertEquals("SUCCESS", ev.getVerificationStatus(), "Verification status must be SUCCESS");
        assertEquals("AUTH_PBKDF2_MATCH", ev.getReasonCode(), "Reason code must match");
    }

    private static void testMockJdbcSecurityEventJson() {
        MockEnvironment env = new MockEnvironment();
        JdbcSecurityEventDao dao = new JdbcSecurityEventDao(env.getSupplier());

        // Valid JSON saving
        SecurityEvent event = new SecurityEvent("2001", "5001", null, "TRANSFER_AUTHORIZATION",
                SecurityEvent.VerificationStatus.SUCCESS, null, "{\"amount\": 500.00, \"currency\": \"INR\"}");
        dao.save(event);
        assertEquals(1, env.getExecutedStatements().size(), "Save statement must execute");

        // Rejection of malformed JSON
        try {
            SecurityEvent malformedEvent = new SecurityEvent("2001", "LOGIN", "FAILED", "BAD_JSON", "{unclosed_json: true");
            dao.save(malformedEvent);
            throw new AssertionError("Should have rejected malformed JSON in event_details");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("JSON"), "Exception must mention JSON syntax");
        }
    }

    private static void testMockJdbcGrantDao() {
        Map<String, Object> grantRow = new HashMap<>();
        grantRow.put("grant_id", 7001L);
        grantRow.put("session_id", 1001L);
        grantRow.put("user_id", 2001L);
        grantRow.put("grant_token_hash", VALID_HASH_64_B);
        grantRow.put("action_type", "SEND_MONEY");
        grantRow.put("recipient_account_id", 3002L);
        grantRow.put("payment_request_id", null);
        grantRow.put("amount", new BigDecimal("1500.00"));
        grantRow.put("resource_reference", "ACC-TRANSFER-001");
        grantRow.put("issued_at", Timestamp.valueOf(LocalDateTime.now().minusMinutes(2)));
        grantRow.put("expires_at", Timestamp.valueOf(LocalDateTime.now().plusMinutes(3)));
        grantRow.put("consumed_at", null);

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(grantRow));
        JdbcVerificationGrantDao dao = new JdbcVerificationGrantDao(env.getSupplier());

        Optional<VerificationGrant> byId = dao.findById("7001");
        assertTrue(byId.isPresent(), "Grant must be retrieved by ID");
        VerificationGrant g = byId.get();
        assertEquals("7001", g.getGrantId(), "Grant ID must match");
        assertEquals("1001", g.getSessionId(), "Session ID must match");
        assertEquals("2001", g.getUserId(), "User ID must match");
        assertEquals(VALID_HASH_64_B, g.getGrantTokenHash(), "Grant token hash must match");
        assertEquals("3002", g.getRecipientAccountId(), "Recipient account ID must match");
        assertEquals(null, g.getPaymentRequestId(), "Payment request ID must be null");
        assertEquals(new BigDecimal("1500.00"), g.getAmount(), "Amount must match exactly");
        assertTrue(g.isValid(), "Grant must be valid");
    }

    private static void testAtomicGrantConsumptionSuccess() {
        MockEnvironment env = new MockEnvironment();
        env.setUpdateRowsAffected(1); // 1 row updated -> success
        JdbcVerificationGrantDao dao = new JdbcVerificationGrantDao(env.getSupplier());

        boolean success = dao.consumeGrant("7001", "2001", "1001", "SEND_MONEY",
                "3002", null, new BigDecimal("1500.00"), "ACC-TRANSFER-001");

        assertTrue(success, "Atomic grant consumption should return true when rowsAffected == 1");
        assertTrue(!env.getExecutedStatements().isEmpty(), "SQL statement must have executed");
        String sql = env.getExecutedStatements().get(0);
        assertTrue(sql.contains("<=>"), "SQL must use MySQL null-safe equality operator (<=>)");
        assertTrue(sql.contains("consumed_at IS NULL"), "SQL must verify unconsumed status");
        assertTrue(sql.contains("expires_at > CURRENT_TIMESTAMP"), "SQL must verify expiry timestamp");
    }

    private static void testAtomicGrantConsumptionReplayRejection() {
        MockEnvironment env = new MockEnvironment();
        env.setUpdateRowsAffected(0); // 0 rows updated -> already consumed or expired
        JdbcVerificationGrantDao dao = new JdbcVerificationGrantDao(env.getSupplier());

        boolean success = dao.consumeGrant("7001", "2001", "1001", "SEND_MONEY",
                "3002", null, new BigDecimal("1500.00"), "ACC-TRANSFER-001");

        assertFalse(success, "Atomic grant consumption must return false on replay attempt (0 rows affected)");
    }

    private static void testAtomicGrantConsumptionContextMismatch() {
        // Test in-memory implementation to verify context mismatch checking logic
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        VerificationGrantDao dao = ds.getVerificationGrantDao();

        VerificationGrant grant = new VerificationGrant("grant-context-test", "sess-1", "user-1",
                VALID_HASH_64_A, "TRANSFER", "acc-target", null, new BigDecimal("250.00"),
                "REF-123", LocalDateTime.now(), LocalDateTime.now().plusMinutes(5), null);
        dao.save(grant);

        // Mismatched amount
        boolean wrongAmount = dao.consumeGrant("grant-context-test", "user-1", "sess-1", "TRANSFER",
                "acc-target", null, new BigDecimal("300.00"), "REF-123");
        assertFalse(wrongAmount, "Grant consumption must fail when amount does not match");

        // Mismatched user_id
        boolean wrongUser = dao.consumeGrant("grant-context-test", "user-2", "sess-1", "TRANSFER",
                "acc-target", null, new BigDecimal("250.00"), "REF-123");
        assertFalse(wrongUser, "Grant consumption must fail when user_id does not match");

        // Mismatched session_id
        boolean wrongSession = dao.consumeGrant("grant-context-test", "user-1", "sess-99", "TRANSFER",
                "acc-target", null, new BigDecimal("250.00"), "REF-123");
        assertFalse(wrongSession, "Grant consumption must fail when session_id does not match");

        // Exactly matching context -> success
        boolean correct = dao.consumeGrant("grant-context-test", "user-1", "sess-1", "TRANSFER",
                "acc-target", null, new BigDecimal("250.00"), "REF-123");
        assertTrue(correct, "Grant consumption must succeed when all context fields match");

        // Replay attempt -> rejection
        boolean replay = dao.consumeGrant("grant-context-test", "user-1", "sess-1", "TRANSFER",
                "acc-target", null, new BigDecimal("250.00"), "REF-123");
        assertFalse(replay, "Grant consumption must fail on replay");
    }

    private static void testAtomicGrantConsumptionExpired() {
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        VerificationGrantDao dao = ds.getVerificationGrantDao();

        // Expired grant (expires_at in past)
        VerificationGrant expiredGrant = new VerificationGrant("grant-expired-test", "sess-1", "user-1",
                VALID_HASH_64_B, "TRANSFER", null, null, null, null,
                LocalDateTime.now().minusMinutes(10), LocalDateTime.now().minusMinutes(1), null);
        dao.save(expiredGrant);

        boolean consumed = dao.consumeGrant(expiredGrant);
        assertFalse(consumed, "Expired grant must not be consumable");
    }

    private static void testSecurityStateModel() {
        SecurityState state = new SecurityState("2001");
        assertEquals(0, state.getFailedAttempts(), "Initial failed attempts must be 0");
        assertFalse(state.isLocked(), "Initial state must not be locked");
        assertEquals(0L, state.getRemainingLockSeconds(), "Remaining lock seconds must be 0");

        // Simulate lockout
        state.setFailedAttempts(3);
        state.setLockedUntil(LocalDateTime.now().plusMinutes(5));
        assertTrue(state.isLocked(), "State with future lockedUntil must be locked");
        assertTrue(state.getRemainingLockSeconds() > 200, "Remaining seconds must be around 300s");
    }

    private static void testMockJdbcSecurityStateDao() {
        Map<String, Object> stateRow = new HashMap<>();
        stateRow.put("user_id", 2001L);
        stateRow.put("failed_attempts", 2);
        stateRow.put("locked_until", null);
        stateRow.put("last_failed_attempt", Timestamp.valueOf(LocalDateTime.now().minusMinutes(1)));
        stateRow.put("last_successful_auth", Timestamp.valueOf(LocalDateTime.now().minusDays(1)));
        stateRow.put("updated_at", Timestamp.valueOf(LocalDateTime.now()));

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(stateRow));
        JdbcSecurityStateDao dao = new JdbcSecurityStateDao(env.getSupplier());

        Optional<SecurityState> stateOpt = dao.findByUserId("2001");
        assertTrue(stateOpt.isPresent(), "SecurityState must be retrieved by userId");
        SecurityState s = stateOpt.get();
        assertEquals("2001", s.getUserId(), "User ID must match");
        assertEquals(2, s.getFailedAttempts(), "Failed attempts must match 2");
        assertEquals(null, s.getLockedUntil(), "lockedUntil must be null");
        assertNotNull(s.getLastFailedAttempt(), "lastFailedAttempt must not be null");
        assertNotNull(s.getLastSuccessfulAuth(), "lastSuccessfulAuth must not be null");
        assertFalse(s.isLocked(), "User with 2 attempts should not be locked");
    }

    private static void testLockoutBehavior() {
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        SecurityStateDao dao = ds.getSecurityStateDao();
        String testUserId = "user-lockout-test-" + System.currentTimeMillis();

        // 1st failed attempt
        dao.recordFailedAttempt(testUserId);
        SecurityState s1 = dao.findByUserId(testUserId).orElseThrow();
        assertEquals(1, s1.getFailedAttempts(), "Failed attempts after attempt 1 must be 1");
        assertFalse(s1.isLocked(), "Must not be locked after attempt 1");

        // 2nd failed attempt
        dao.recordFailedAttempt(testUserId);
        SecurityState s2 = dao.findByUserId(testUserId).orElseThrow();
        assertEquals(2, s2.getFailedAttempts(), "Failed attempts after attempt 2 must be 2");
        assertFalse(s2.isLocked(), "Must not be locked after attempt 2");

        // 3rd failed attempt -> triggers 5-minute lockout
        dao.recordFailedAttempt(testUserId);
        SecurityState s3 = dao.findByUserId(testUserId).orElseThrow();
        assertEquals(3, s3.getFailedAttempts(), "Failed attempts after attempt 3 must be 3");
        assertTrue(s3.isLocked(), "Account must be LOCKED after 3 consecutive failed attempts");
        assertTrue(s3.getRemainingLockSeconds() > 250, "Lockout duration must be approximately 300 seconds (5 minutes)");
    }

    private static void testAuthSuccessReset() {
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        SecurityStateDao dao = ds.getSecurityStateDao();
        String testUserId = "user-reset-test-" + System.currentTimeMillis();

        // Simulate 2 failed attempts
        dao.recordFailedAttempt(testUserId);
        dao.recordFailedAttempt(testUserId);
        assertEquals(2, dao.findByUserId(testUserId).orElseThrow().getFailedAttempts(), "Must have 2 failed attempts");

        // Successful authentication
        dao.resetFailedAttempts(testUserId);
        SecurityState resetState = dao.findByUserId(testUserId).orElseThrow();
        assertEquals(0, resetState.getFailedAttempts(), "Failed attempts must be reset to 0");
        assertEquals(null, resetState.getLockedUntil(), "lockedUntil must be cleared to null");
        assertNotNull(resetState.getLastSuccessfulAuth(), "last_successful_auth must be recorded");
        assertFalse(resetState.isLocked(), "Account must not be locked after reset");
    }

    private static void testInMemoryDataStorePhase2D() {
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        assertNotNull(ds.getSessionDao(), "SessionDao must be accessible");
        assertNotNull(ds.getSecurityEventDao(), "SecurityEventDao must be accessible");
        assertNotNull(ds.getVerificationGrantDao(), "VerificationGrantDao must be accessible");
        assertNotNull(ds.getSecurityStateDao(), "SecurityStateDao must be accessible");
    }

    // --- ASSERTION HELPERS ---
    private static void assertTrue(boolean condition, String message) {
        if (!condition) throw new AssertionError("Assertion Failed: " + message);
    }

    private static void assertFalse(boolean condition, String message) {
        if (condition) throw new AssertionError("Assertion Failed: " + message);
    }

    private static void assertNotNull(Object obj, String message) {
        if (obj == null) throw new AssertionError("Null Assertion Failed: " + message);
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Assertion Failed: " + message + " [Expected: " + expected + ", Actual: " + actual + "]");
        }
    }

    // --- MOCK JDBC INFRASTRUCTURE ---

    private static class MockEnvironment {
        private final List<String> executedStatements = new ArrayList<>();
        private List<Map<String, Object>> queryResults = Collections.emptyList();
        private int updateRowsAffected = 1;

        void setQueryResults(List<Map<String, Object>> rows) {
            this.queryResults = rows;
        }

        void setUpdateRowsAffected(int rows) {
            this.updateRowsAffected = rows;
        }

        List<String> getExecutedStatements() {
            return executedStatements;
        }

        ConnectionSupplier getSupplier() {
            return () -> (Connection) Proxy.newProxyInstance(
                    JdbcPhase2DTestSuite.class.getClassLoader(),
                    new Class[]{Connection.class},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("prepareStatement".equals(name)) {
                            String sql = (String) args[0];
                            executedStatements.add(sql);
                            return createPreparedStatement(sql);
                        }
                        if ("close".equals(name)) return null;
                        if ("isClosed".equals(name)) return false;
                        return null;
                    }
            );
        }

        private PreparedStatement createPreparedStatement(String sql) {
            return (PreparedStatement) Proxy.newProxyInstance(
                    JdbcPhase2DTestSuite.class.getClassLoader(),
                    new Class[]{PreparedStatement.class},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("executeQuery".equals(name)) {
                            return createResultSet(queryResults);
                        }
                        if ("executeUpdate".equals(name)) {
                            return updateRowsAffected;
                        }
                        if ("getGeneratedKeys".equals(name)) {
                            Map<String, Object> keyRow = new HashMap<>();
                            keyRow.put("1", 9999L);
                            return createResultSet(Collections.singletonList(keyRow));
                        }
                        if ("close".equals(name)) return null;
                        return null; // Ignore parameter setter calls
                    }
            );
        }

        private ResultSet createResultSet(List<Map<String, Object>> rows) {
            final int[] cursor = {-1};
            final boolean[] wasNull = {false};

            return (ResultSet) Proxy.newProxyInstance(
                    JdbcPhase2DTestSuite.class.getClassLoader(),
                    new Class[]{ResultSet.class},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("next".equals(name)) {
                            cursor[0]++;
                            return cursor[0] < rows.size();
                        }
                        if ("close".equals(name)) return null;
                        if ("wasNull".equals(name)) return wasNull[0];

                        if (cursor[0] < 0 || cursor[0] >= rows.size()) {
                            throw new SQLException("Cursor out of bounds");
                        }
                        Map<String, Object> row = rows.get(cursor[0]);
                        Object col = args[0];
                        Object val = row.get(col);
                        wasNull[0] = (val == null);

                        if ("getString".equals(name)) return val != null ? String.valueOf(val) : null;
                        if ("getLong".equals(name)) return (val instanceof Number) ? ((Number) val).longValue() : 0L;
                        if ("getInt".equals(name)) return (val instanceof Number) ? ((Number) val).intValue() : 0;
                        if ("getBigDecimal".equals(name)) return (val instanceof BigDecimal) ? val : null;
                        if ("getTimestamp".equals(name)) return (val instanceof Timestamp) ? val : null;
                        return null;
                    }
            );
        }
    }
}

