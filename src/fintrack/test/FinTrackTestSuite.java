package fintrack.test;

import fintrack.dao.*;
import fintrack.dao.InMemoryDataStore;
import fintrack.model.*;
import fintrack.service.*;
import fintrack.service.SecurityService.VerificationResult;
import fintrack.util.QRCodeUtil;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Automated Test Suite for FinTrack & Section 15 Security Integration.
 * Validates cryptographic password verification, account lockout, service authorization,
 * atomic balance consistency, duplicate prevention, and automatic spending limit alerts.
 */
public class FinTrackTestSuite {

    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("   FINTRACK AUTOMATED TEST SUITE EXECUTION        ");
        System.out.println("==================================================");

        runTest("Password Verification & Hash Matching", FinTrackTestSuite::testPasswordVerificationSuccess);
        runTest("Brute-Force Lockout (3 Failed Attempts)", FinTrackTestSuite::testPasswordLockout);
        runTest("Service-Level Security Authorization Enforcement", FinTrackTestSuite::testDirectServiceInvocationRejection);
        runTest("Single-Use Security Token Protection (No Replay)", FinTrackTestSuite::testTokenSingleUseProtection);
        runTest("Balance Security Masking & Token Unmasking", FinTrackTestSuite::testBalanceMaskingAndUnmasking);
        runTest("Atomic Payment Processing & Balance Consistency", FinTrackTestSuite::testAtomicPayment);
        runTest("Duplicate Payment Prevention (Idempotency)", FinTrackTestSuite::testDuplicatePaymentPrevention);
        runTest("Pre-Payment Spending Limit Breach Detection", FinTrackTestSuite::testPrePaymentSpendingLimitWarning);
        runTest("Automatic Spending Limit Threshold Alerts (Section 8.B)", FinTrackTestSuite::testSpendingLimitAlerts);
        runTest("QR Code Payment URI Generation & Parsing", FinTrackTestSuite::testQRCodeProcessing);
        runTest("Phase 1 User Model & UserDao Alignment (Email & Binary Salt)", FinTrackTestSuite::testPhase1UserSchemaAlignment);
        runTest("Phase 1 Account & Transaction DAO Account-Level Alignment", FinTrackTestSuite::testPhase1AccountTransactionAlignment);
        runTest("Phase 1 AuthSession & PaymentRequest DAO Integration", FinTrackTestSuite::testPhase1SessionAndPaymentRequest);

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

    private static void testPasswordVerificationSuccess() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SecurityService security = new SecurityService(dataStore.getUserDao());

        VerificationResult res = security.verifyPassword("user-alex", "password123", "TEST_OP");
        assertTrue(res.isSuccess(), "Verification should succeed for correct password");
        assertNotNull(res.getToken(), "A valid SecurityToken should be issued on success");
        assertTrue(res.getToken().isValid("user-alex", "TEST_OP"), "Token should be valid for Alex and TEST_OP");
    }

    private static void testPasswordLockout() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SecurityService security = new SecurityService(dataStore.getUserDao());
        String testUserId = "user-rahul";

        security.unlockUser(testUserId); // ensure clean state

        // Attempt 1: wrong
        VerificationResult r1 = security.verifyPassword(testUserId, "wrong1", "OP");
        assertFalse(r1.isSuccess(), "Attempt 1 should fail");
        assertFalse(r1.isLocked(), "Should not be locked after 1 attempt");

        // Attempt 2: wrong
        VerificationResult r2 = security.verifyPassword(testUserId, "wrong2", "OP");
        assertFalse(r2.isSuccess(), "Attempt 2 should fail");
        assertFalse(r2.isLocked(), "Should not be locked after 2 attempts");

        // Attempt 3: wrong -> should trigger lockout!
        VerificationResult r3 = security.verifyPassword(testUserId, "wrong3", "OP");
        assertFalse(r3.isSuccess(), "Attempt 3 should fail");
        assertTrue(r3.isLocked(), "User should be locked after 3 consecutive failures");
        assertTrue(r3.getRemainingLockSeconds() > 0, "Remaining lock time should be positive");

        // Attempt 4: even with correct password, must be blocked while locked!
        VerificationResult r4 = security.verifyPassword(testUserId, "password123", "OP");
        assertFalse(r4.isSuccess(), "Attempt while locked must be rejected");
        assertTrue(r4.isLocked(), "Account should still indicate locked");

        // Clean up
        security.unlockUser(testUserId);
    }

    private static void testDirectServiceInvocationRejection() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SecurityService security = new SecurityService(dataStore.getUserDao());
        SpendingAlertService alertService = new SpendingAlertService(dataStore.getSpendingLimitDao(), dataStore.getTransactionDao());
        TransactionService txService = new TransactionService(dataStore.getUserDao(), dataStore.getAccountDao(),
                dataStore.getTransactionDao(), dataStore.getChatDao(), security, alertService);

        // Attempt to call sendMoney with null SecurityToken
        try {
            txService.sendMoney("user-alex", "priya@fintrack", new BigDecimal("100.00"),
                    TransactionCategory.TRANSFER, "Sneak payment", "key-sneak", null, "SEND_MONEY");
            throw new RuntimeException("SecurityException was expected for null token!");
        } catch (SecurityException ex) {
            // Success: properly rejected by service layer
            assertTrue(ex.getMessage().contains("rejected"), "Error message should mention rejection");
        } catch (Exception e) {
            throw new RuntimeException("Unexpected exception: " + e.getMessage());
        }
    }

    private static void testTokenSingleUseProtection() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SecurityService security = new SecurityService(dataStore.getUserDao());
        SpendingAlertService alertService = new SpendingAlertService(dataStore.getSpendingLimitDao(), dataStore.getTransactionDao());
        TransactionService txService = new TransactionService(dataStore.getUserDao(), dataStore.getAccountDao(),
                dataStore.getTransactionDao(), dataStore.getChatDao(), security, alertService);

        // Acquire valid token
        VerificationResult res = security.verifyPassword("user-alex", "password123", "SEND_MONEY");
        SecurityToken token = res.getToken();
        assertNotNull(token, "Token must not be null");

        // Use token once -> should succeed
        try {
            Receipt r = txService.sendMoney("user-alex", "priya@fintrack", new BigDecimal("50.00"),
                    TransactionCategory.TRANSFER, "First legit use", "key-token-1", token, "SEND_MONEY");
            assertNotNull(r, "Receipt should be generated");
        } catch (Exception e) {
            throw new RuntimeException("First payment should succeed: " + e.getMessage());
        }

        // Attempt to replay the same token -> MUST BE REJECTED!
        try {
            txService.sendMoney("user-alex", "priya@fintrack", new BigDecimal("50.00"),
                    TransactionCategory.TRANSFER, "Replay attack", "key-token-2", token, "SEND_MONEY");
            throw new RuntimeException("Reusing a consumed token must be rejected with SecurityException!");
        } catch (SecurityException ex) {
            // Expected
        } catch (Exception e) {
            throw new RuntimeException("Unexpected exception on replay: " + e.getMessage());
        }
    }

    private static void testBalanceMaskingAndUnmasking() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SecurityService security = new SecurityService(dataStore.getUserDao());
        AccountService accService = new AccountService(dataStore.getAccountDao(), dataStore.getTransactionDao(), security);

        // Check masked balance
        String masked = accService.getMaskedBalance("user-alex");
        assertEquals("₹ ••••••••", masked, "Default balance must be masked");

        // Attempt unmask without token -> should fail
        try {
            accService.getUnmaskedBalanceWithToken("user-alex", null);
            throw new RuntimeException("Unmasking without token must throw SecurityException");
        } catch (SecurityException ignored) {
        }

        // Unmask with valid token
        VerificationResult vRes = security.verifyPassword("user-alex", "password123", "UNMASK_BALANCE");
        BigDecimal unmasked = accService.getUnmaskedBalanceWithToken("user-alex", vRes.getToken());
        assertTrue(unmasked.compareTo(BigDecimal.ZERO) > 0, "Unmasked balance should be positive numeric value");
    }

    private static void testAtomicPayment() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SecurityService security = new SecurityService(dataStore.getUserDao());
        SpendingAlertService alertService = new SpendingAlertService(dataStore.getSpendingLimitDao(), dataStore.getTransactionDao());
        TransactionService txService = new TransactionService(dataStore.getUserDao(), dataStore.getAccountDao(),
                dataStore.getTransactionDao(), dataStore.getChatDao(), security, alertService);
        AccountService accService = new AccountService(dataStore.getAccountDao(), dataStore.getTransactionDao(), security);

        BigDecimal alexBefore = accService.getDirectBalance("user-alex");
        BigDecimal priyaBefore = accService.getDirectBalance("user-priya");

        BigDecimal transferAmount = new BigDecimal("500.00");

        VerificationResult auth = security.verifyPassword("user-alex", "password123", "SEND_MONEY");
        try {
            Receipt receipt = txService.sendMoney("user-alex", "priya@fintrack", transferAmount,
                    TransactionCategory.TRANSFER, "Testing atomic transfer", "key-atomic-1", auth.getToken(), "SEND_MONEY");
            assertNotNull(receipt, "Receipt must be returned");

            BigDecimal alexAfter = accService.getDirectBalance("user-alex");
            BigDecimal priyaAfter = accService.getDirectBalance("user-priya");

            assertEquals(alexBefore.subtract(transferAmount), alexAfter, "Sender balance must decrease by exact amount");
            assertEquals(priyaBefore.add(transferAmount), priyaAfter, "Receiver balance must increase by exact amount");

        } catch (Exception e) {
            throw new RuntimeException("Atomic payment failed: " + e.getMessage());
        }
    }

    private static void testDuplicatePaymentPrevention() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SecurityService security = new SecurityService(dataStore.getUserDao());
        SpendingAlertService alertService = new SpendingAlertService(dataStore.getSpendingLimitDao(), dataStore.getTransactionDao());
        TransactionService txService = new TransactionService(dataStore.getUserDao(), dataStore.getAccountDao(),
                dataStore.getTransactionDao(), dataStore.getChatDao(), security, alertService);
        AccountService accService = new AccountService(dataStore.getAccountDao(), dataStore.getTransactionDao(), security);

        String idempKey = "idemp-duplicate-test-" + System.currentTimeMillis();

        VerificationResult auth1 = security.verifyPassword("user-alex", "password123", "SEND_MONEY");
        try {
            // First submission
            Receipt r1 = txService.sendMoney("user-alex", "priya@fintrack", new BigDecimal("100.00"),
                    TransactionCategory.TRANSFER, "Initial Payment", idempKey, auth1.getToken(), "SEND_MONEY");
            BigDecimal balanceAfterFirst = accService.getDirectBalance("user-alex");

            // Second submission with SAME idempotency key (simulating network duplicate / double click)
            VerificationResult auth2 = security.verifyPassword("user-alex", "password123", "SEND_MONEY");
            Receipt r2 = txService.sendMoney("user-alex", "priya@fintrack", new BigDecimal("100.00"),
                    TransactionCategory.TRANSFER, "Duplicate Payment", idempKey, auth2.getToken(), "SEND_MONEY");
            BigDecimal balanceAfterSecond = accService.getDirectBalance("user-alex");

            assertEquals(r1.getReferenceNumber(), r2.getReferenceNumber(), "Should return existing transaction reference");
            assertEquals(balanceAfterFirst, balanceAfterSecond, "Balance must NOT be deducted a second time!");

        } catch (Exception e) {
            throw new RuntimeException("Duplicate prevention test error: " + e.getMessage());
        }
    }

    private static void testPrePaymentSpendingLimitWarning() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SpendingAlertService alertService = new SpendingAlertService(dataStore.getSpendingLimitDao(), dataStore.getTransactionDao());

        // Set Daily Limit for Alex to ₹1,000
        alertService.updateLimit("user-alex", SpendingLimitType.DAILY, new BigDecimal("1000.00"));

        // Attempt a consumption payment of ₹1,500
        java.util.Optional<String> warning = alertService.checkPrePaymentLimitWarning("user-alex", new BigDecimal("1500.00"), true);
        assertTrue(warning.isPresent(), "Pre-payment limit warning must be triggered when spending exceeds limit");
        assertTrue(warning.get().contains("EXCEEDED"), "Warning message must specify that the limit will be exceeded");

        // Attempt peer transfer (non-consumption) -> Should NOT trigger limit warning!
        java.util.Optional<String> transferWarning = alertService.checkPrePaymentLimitWarning("user-alex", new BigDecimal("1500.00"), false);
        assertFalse(transferWarning.isPresent(), "Non-consumption transfers must not trigger spending limit warnings");
    }

    private static void testSpendingLimitAlerts() {
        InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
        SecurityService security = new SecurityService(dataStore.getUserDao());
        SpendingAlertService alertService = new SpendingAlertService(dataStore.getSpendingLimitDao(), dataStore.getTransactionDao());
        TransactionService txService = new TransactionService(dataStore.getUserDao(), dataStore.getAccountDao(),
                dataStore.getTransactionDao(), dataStore.getChatDao(), security, alertService);

        // Set Daily limit for Alex to ₹3,000
        alertService.updateLimit("user-alex", SpendingLimitType.DAILY, new BigDecimal("3000.00"));

        // Incur consumption expense of ₹2,000 (total today will cross 80% threshold!)
        VerificationResult auth = security.verifyPassword("user-alex", "password123", "SEND_MONEY");
        try {
            txService.sendMoney("user-alex", "restaurant@fintrack", new BigDecimal("2000.00"),
                    TransactionCategory.FOOD, "Team Celebration Dinner", "idemp-expense-test", auth.getToken(), "SEND_MONEY");

            // Check if alert generated
            List<SpendingAlert> alerts = alertService.getAlertHistory("user-alex");
            boolean has80orMore = alerts.stream().anyMatch(a -> a.getLimitType() == SpendingLimitType.DAILY && a.getThresholdPercent() >= 80);
            assertTrue(has80orMore, "Spending alert must be triggered when 80%+ threshold is breached");

        } catch (Exception e) {
            throw new RuntimeException("Spending limit test failed: " + e.getMessage());
        }
    }

    private static void testQRCodeProcessing() {
        String uri = QRCodeUtil.buildPaymentUri("alex@fintrack", "Alex Morgan", "1500.00");
        assertTrue(uri.startsWith("fintrack://pay?id=alex@fintrack"), "URI must begin with protocol prefix");

        Map<String, String> parsed = QRCodeUtil.parsePaymentUri(uri);
        assertEquals("alex@fintrack", parsed.get("id"), "Payment ID must match");
        assertEquals("Alex Morgan", parsed.get("name"), "Name must match");
        assertEquals("1500.00", parsed.get("am"), "Amount must match");
    }

    private static void testPhase1UserSchemaAlignment() {
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        UserDao userDao = ds.getUserDao();

        // 1. Verify findByEmail
        java.util.Optional<User> userOpt = userDao.findByEmail("alex@fintrack.com");
        assertTrue(userOpt.isPresent(), "User must be found by email 'alex@fintrack.com'");
        User user = userOpt.get();

        // 2. Verify schema-aligned attributes
        assertEquals("Alex Morgan", user.getFullName(), "Full name must match");
        assertEquals("alex@fintrack.com", user.getEmail(), "Email must match");
        assertEquals("9876543210", user.getPhone(), "Phone must match");
        assertEquals("SHA-256", user.getPasswordAlgorithm(), "Password algorithm must match");
        assertTrue(user.getPasswordIterations() > 0, "Password iterations must be positive");
        assertEquals("ACTIVE", user.getAccountStatus(), "Account status must be ACTIVE");

        // 3. Verify binary salt retrieval
        byte[] salt = user.getPasswordSalt();
        assertNotNull(salt, "Binary password salt must not be null");
        assertTrue(salt.length > 0, "Binary password salt must have non-zero length");
    }

    private static void testPhase1AccountTransactionAlignment() {
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        AccountDao accountDao = ds.getAccountDao();
        TransactionDao txDao = ds.getTransactionDao();

        // 1. Verify findByAccountNumber
        java.util.Optional<Account> accOpt = accountDao.findByAccountNumber("FT-10001");
        assertTrue(accOpt.isPresent(), "Account must be found by account number 'FT-10001'");
        Account acc = accOpt.get();
        assertEquals("acc-alex", acc.getAccountId(), "Account ID must match");
        assertEquals("user-alex", acc.getUserId(), "User ID must match");

        // 2. Verify findByAccountId for transactions
        List<Transaction> alexTxs = txDao.findByAccountId("acc-alex");
        assertTrue(!alexTxs.isEmpty(), "Account acc-alex must have associated transactions");

        // Verify sender account query
        List<Transaction> sentTxs = txDao.findBySenderAccountId("acc-alex");
        assertTrue(!sentTxs.isEmpty(), "Sent transactions for acc-alex must not be empty");

        // Verify receiver account query
        List<Transaction> receivedTxs = txDao.findByReceiverAccountId("acc-alex");
        assertTrue(!receivedTxs.isEmpty(), "Received transactions for acc-alex must not be empty");
    }

    private static void testPhase1SessionAndPaymentRequest() {
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        fintrack.dao.SessionDao sessionDao = ds.getSessionDao();
        fintrack.dao.PaymentRequestDao prDao = ds.getPaymentRequestDao();

        // 1. AuthSession
        java.util.Optional<AuthSession> sessionOpt = sessionDao.findById("sess-alex-1");
        assertTrue(sessionOpt.isPresent(), "Demo session must exist");
        AuthSession session = sessionOpt.get();
        assertTrue(session.isValid(), "Demo session must be valid");
        assertEquals("user-alex", session.getUserId(), "Session user ID must match");

        java.util.Optional<AuthSession> byHash = sessionDao.findByTokenHash("token-hash-alex-desktop-demo");
        assertTrue(byHash.isPresent(), "Session must be findable by token hash");

        // 2. PaymentRequest
        List<PaymentRequest> alexPrs = prDao.findByAccountId("acc-alex");
        assertTrue(!alexPrs.isEmpty(), "Payment requests for acc-alex must exist");
        PaymentRequest pr = prDao.findById("req-1").orElseThrow();
        assertTrue(pr.isPending(), "Payment request req-1 should be PENDING");
        assertEquals("acc-rahul", pr.getRequesterAccountId(), "Requester must be acc-rahul");
        assertEquals("acc-alex", pr.getPayerAccountId(), "Payer must be acc-alex");
    }

    // Assert helpers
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
        if (expected == null && actual == null) return;
        if (expected != null && expected.equals(actual)) return;
        throw new AssertionError(message + " (Expected: " + expected + ", Actual: " + actual + ")");
    }
}
