package fintrack.test;

import fintrack.dao.InMemoryDataStore;
import fintrack.dao.PaymentRequestDao;
import fintrack.dao.SpendingLimitDao;
import fintrack.dao.TransactionDao;
import fintrack.dao.jdbc.ConnectionSupplier;
import fintrack.dao.jdbc.JdbcBudgetDao;
import fintrack.dao.jdbc.JdbcChatDao;
import fintrack.dao.jdbc.JdbcContactDao;
import fintrack.dao.jdbc.JdbcPaymentRequestDao;
import fintrack.dao.jdbc.JdbcSpendingLimitDao;
import fintrack.dao.jdbc.JdbcTransactionDao;
import fintrack.model.*;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Comprehensive Unit and Mock JDBC Test Suite for Phase 2E: Financial JDBC DAO Layer.
 * Tests:
 * 1. Transaction constraints: positive amounts, mandatory idempotency keys, sender/receiver account presence.
 * 2. PaymentRequest constraints: positive amounts, distinct requester/payer accounts, valid status enum.
 * 3. SpendingLimit constraints: positive amounts, valid period types (DAILY, WEEKLY, MONTHLY).
 * 4. Mock JdbcTransactionDao: save, retrieval by ID, idempotency key, account ID, and user ID.
 * 5. Mock JdbcTransactionDao: deposits (null sender_account_id) and withdrawals (null receiver_account_id) with LEFT JOIN preservation.
 * 6. Deterministic reference number parsing ("FTX-%08d" -> transaction_id).
 * 7. Mock JdbcPaymentRequestDao: save, query by requester/payer/account ID, and status lifecycle updates.
 * 8. Mock JdbcSpendingLimitDao: save, query by account ID + period type, joined query by user ID, and update.
 * 9. SpendingAlert threshold tracking and in-memory alert compatibility.
 * 10. Backward compatibility with InMemoryDataStore.
 */
public class JdbcPhase2ETestSuite {

    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK PHASE 2E FINANCIAL JDBC DAO TEST SUITE ");
        System.out.println("  Scope: transactions, payment_requests,          ");
        System.out.println("         spending_limits                          ");
        System.out.println("  Execution Mode: Mock JDBC & Unit Verification   ");
        System.out.println("==================================================");

        // Group 1: Model & Input Constraints Validation
        runTest("Test 01: Transaction Model Validation (Amount & Idempotency Key)", JdbcPhase2ETestSuite::testTransactionValidation);
        runTest("Test 02: PaymentRequest Model Validation (Amount & Distinct Accounts)", JdbcPhase2ETestSuite::testPaymentRequestValidation);
        runTest("Test 03: SpendingLimit Model Validation (Amount & Period Types)", JdbcPhase2ETestSuite::testSpendingLimitValidation);

        // Group 2: Mock JdbcTransactionDao Transfer Operations
        runTest("Test 04: Mock JdbcTransactionDao - Save Transfer Transaction", JdbcPhase2ETestSuite::testMockTransactionSave);
        runTest("Test 05: Mock JdbcTransactionDao - Query by ID and Idempotency Key", JdbcPhase2ETestSuite::testMockTransactionQueryByIdAndKey);
        runTest("Test 06: Mock JdbcTransactionDao - Query by Account ID and User ID", JdbcPhase2ETestSuite::testMockTransactionQueryByAccountAndUser);
        runTest("Test 07: Mock JdbcTransactionDao - Reference Number Parsing (FTX-00000042)", JdbcPhase2ETestSuite::testTransactionReferenceNumber);

        // Group 3: Deposit & Withdrawal Special Handling
        runTest("Test 08: Mock JdbcTransactionDao - Deposit (Null sender_account_id) Preservation", JdbcPhase2ETestSuite::testDepositPreservation);
        runTest("Test 09: Mock JdbcTransactionDao - Withdrawal (Null receiver_account_id) Preservation", JdbcPhase2ETestSuite::testWithdrawalPreservation);

        // Group 4: Mock JdbcPaymentRequestDao Operations
        runTest("Test 10: Mock JdbcPaymentRequestDao - Save and Query Mapping", JdbcPhase2ETestSuite::testMockPaymentRequestSaveAndQuery);
        runTest("Test 11: Mock JdbcPaymentRequestDao - Query by Requester, Payer, and Account", JdbcPhase2ETestSuite::testMockPaymentRequestQueries);
        runTest("Test 12: Mock JdbcPaymentRequestDao - Update Status & Settlement Link", JdbcPhase2ETestSuite::testMockPaymentRequestUpdate);

        // Group 5: Mock JdbcSpendingLimitDao Operations
        runTest("Test 13: Mock JdbcSpendingLimitDao - Save and Query by Account + Period Type", JdbcPhase2ETestSuite::testMockSpendingLimitSaveAndQuery);
        runTest("Test 14: Mock JdbcSpendingLimitDao - Joined Query by User ID", JdbcPhase2ETestSuite::testMockSpendingLimitJoinedUserQuery);
        runTest("Test 15: Mock JdbcSpendingLimitDao - Update Limit Amount", JdbcPhase2ETestSuite::testMockSpendingLimitUpdate);
        runTest("Test 16: Mock JdbcSpendingLimitDao - Alert Recording & Threshold Tracking", JdbcPhase2ETestSuite::testSpendingAlerts);

        // Group 6: In-Memory DataStore Backward Compatibility
        runTest("Test 17: InMemoryDataStore Integration for Phase 2E DAOs", JdbcPhase2ETestSuite::testInMemoryDataStorePhase2E);

        // Group 7: Mock JdbcContactDao, JdbcChatDao, JdbcBudgetDao
        runTest("Test 18: Mock JdbcContactDao - Save, Query, and Delete", JdbcPhase2ETestSuite::testMockContactDao);
        runTest("Test 19: Mock JdbcChatDao - Save, Conversation Query, and Update", JdbcPhase2ETestSuite::testMockChatDao);
        runTest("Test 20: Mock JdbcBudgetDao - Save, Query by Period, and Update", JdbcPhase2ETestSuite::testMockBudgetDao);

        System.out.println("==================================================");
        System.out.println("PHASE 2E TEST SUITE SUMMARY: " + testsPassed + " Passed, " + testsFailed + " Failed.");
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

    private static void testTransactionValidation() {
        MockEnvironment env = new MockEnvironment();
        JdbcTransactionDao dao = new JdbcTransactionDao(env.getSupplier());

        // Null transaction rejection
        assertThrows(IllegalArgumentException.class, () -> dao.save(null), "Null transaction must be rejected");

        // Zero / negative amount rejection
        Transaction zeroAmountTx = new Transaction(null, "10", "20", BigDecimal.ZERO, TransactionType.TRANSFER,
                "Zero amount", "SUCCESS", "idem-001", LocalDateTime.now(), null, "1", "2", "Alice", "Bob", TransactionCategory.OTHER);
        assertThrows(IllegalArgumentException.class, () -> dao.save(zeroAmountTx), "Zero amount must be rejected");

        Transaction negAmountTx = new Transaction(null, "10", "20", new BigDecimal("-50.00"), TransactionType.TRANSFER,
                "Negative amount", "SUCCESS", "idem-002", LocalDateTime.now(), null, "1", "2", "Alice", "Bob", TransactionCategory.OTHER);
        assertThrows(IllegalArgumentException.class, () -> dao.save(negAmountTx), "Negative amount must be rejected");

        // Missing idempotency key rejection
        Transaction missingKeyTx = new Transaction(null, "10", "20", new BigDecimal("100.00"), TransactionType.TRANSFER,
                "No key", "SUCCESS", null, LocalDateTime.now(), null, "1", "2", "Alice", "Bob", TransactionCategory.OTHER);
        assertThrows(IllegalArgumentException.class, () -> dao.save(missingKeyTx), "Null idempotency key must be rejected");

        Transaction emptyKeyTx = new Transaction(null, "10", "20", new BigDecimal("100.00"), TransactionType.TRANSFER,
                "Empty key", "SUCCESS", "   ", LocalDateTime.now(), null, "1", "2", "Alice", "Bob", TransactionCategory.OTHER);
        assertThrows(IllegalArgumentException.class, () -> dao.save(emptyKeyTx), "Blank idempotency key must be rejected");

        // Both accounts null rejection
        Transaction noAccountsTx = new Transaction(null, null, null, new BigDecimal("100.00"), TransactionType.TRANSFER,
                "No accounts", "SUCCESS", "idem-003", LocalDateTime.now(), null, "1", "2", "Alice", "Bob", TransactionCategory.OTHER);
        assertThrows(IllegalArgumentException.class, () -> dao.save(noAccountsTx), "Transaction without accounts must be rejected");

        // Invalid transaction status rejection
        Transaction badStatusTx = new Transaction(null, "10", "20", new BigDecimal("100.00"), TransactionType.TRANSFER,
                "Bad status", "INVALID_STATUS", "idem-004", LocalDateTime.now(), null, "1", "2", "Alice", "Bob", TransactionCategory.OTHER);
        assertThrows(IllegalArgumentException.class, () -> dao.save(badStatusTx), "Invalid transaction status must be rejected");
    }

    private static void testPaymentRequestValidation() {
        MockEnvironment env = new MockEnvironment();
        JdbcPaymentRequestDao dao = new JdbcPaymentRequestDao(env.getSupplier());

        // Null request rejection
        assertThrows(IllegalArgumentException.class, () -> dao.save(null), "Null request must be rejected");

        // Zero / negative amount rejection
        PaymentRequest zeroReq = new PaymentRequest("10", "20", BigDecimal.ZERO, LocalDateTime.now().plusDays(1));
        assertThrows(IllegalArgumentException.class, () -> dao.save(zeroReq), "Zero amount payment request must be rejected");

        // Same requester and payer account rejection
        PaymentRequest sameAccountReq = new PaymentRequest("10", "10", new BigDecimal("150.00"), LocalDateTime.now().plusDays(1));
        assertThrows(IllegalArgumentException.class, () -> dao.save(sameAccountReq), "Identical requester and payer account must be rejected");

        // Invalid status rejection (including unsupported SETTLED and CANCELLED)
        PaymentRequest badStatusReq = new PaymentRequest("1", "10", "20", new BigDecimal("150.00"), "INVALID_STATUS", null, LocalDateTime.now().plusDays(1), LocalDateTime.now());
        assertThrows(IllegalArgumentException.class, () -> dao.save(badStatusReq), "Invalid payment request status must be rejected");

        PaymentRequest settledReq = new PaymentRequest("1", "10", "20", new BigDecimal("150.00"), "SETTLED", null, LocalDateTime.now().plusDays(1), LocalDateTime.now());
        assertThrows(IllegalArgumentException.class, () -> dao.save(settledReq), "Unsupported SETTLED status must be rejected");

        PaymentRequest cancelledReq = new PaymentRequest("1", "10", "20", new BigDecimal("150.00"), "CANCELLED", null, LocalDateTime.now().plusDays(1), LocalDateTime.now());
        assertThrows(IllegalArgumentException.class, () -> dao.save(cancelledReq), "Unsupported CANCELLED status must be rejected");
    }

    private static void testSpendingLimitValidation() {
        MockEnvironment env = new MockEnvironment();
        JdbcSpendingLimitDao dao = new JdbcSpendingLimitDao(env.getSupplier());

        // Null limit rejection
        assertThrows(IllegalArgumentException.class, () -> dao.save(null), "Null spending limit must be rejected");

        // Zero / negative amount rejection
        SpendingLimit zeroLimit = new SpendingLimit(null, "10", "1", SpendingLimitType.DAILY, BigDecimal.ZERO, LocalDateTime.now());
        assertThrows(IllegalArgumentException.class, () -> dao.save(zeroLimit), "Zero limit amount must be rejected");

        SpendingLimit negLimit = new SpendingLimit(null, "10", "1", SpendingLimitType.MONTHLY, new BigDecimal("-500.00"), LocalDateTime.now());
        assertThrows(IllegalArgumentException.class, () -> dao.save(negLimit), "Negative limit amount must be rejected");
    }

    private static void testMockTransactionSave() {
        MockEnvironment env = new MockEnvironment();
        JdbcTransactionDao dao = new JdbcTransactionDao(env.getSupplier());

        Transaction tx = new Transaction(null, "10", "20", new BigDecimal("750.50"), TransactionType.TRANSFER,
                "Dinner split", "SUCCESS", "idem-transfer-750", LocalDateTime.now(), null, "1", "2", "Alice", "Bob", TransactionCategory.OTHER);

        dao.save(tx);
        assertEquals(1, env.getExecutedStatements().size(), "One INSERT statement must be executed");
        String sql = env.getExecutedStatements().get(0);
        assertTrue(sql.contains("INSERT INTO transactions"), "Must be INSERT INTO transactions");
        assertTrue(sql.contains("sender_account_id"), "Must include sender_account_id");
        assertTrue(sql.contains("receiver_account_id"), "Must include receiver_account_id");
        assertTrue(sql.contains("idempotency_key"), "Must include idempotency_key");
    }

    private static void testMockTransactionQueryByIdAndKey() {
        Map<String, Object> txRow = createMockTransactionRow(42L, 10L, 20L, "TRANSFER", new BigDecimal("1200.00"),
                "SUCCESS", "idem-tx-42", "Office equipment", 101L, "Alice Morgan", 102L, "Bob Smith");

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(txRow));
        JdbcTransactionDao dao = new JdbcTransactionDao(env.getSupplier());

        // Find by ID
        Optional<Transaction> byId = dao.findById("42");
        assertTrue(byId.isPresent(), "Transaction must be found by ID");
        Transaction tx = byId.get();
        assertEquals("42", tx.getTransactionId(), "Transaction ID must match");
        assertEquals("10", tx.getSenderAccountId(), "Sender account ID must match");
        assertEquals("20", tx.getReceiverAccountId(), "Receiver account ID must match");
        assertEquals(new BigDecimal("1200.00"), tx.getAmount(), "Amount must match");
        assertEquals(TransactionType.TRANSFER, tx.getType(), "Type must be TRANSFER");
        assertEquals("Alice Morgan", tx.getSenderName(), "Sender name must be resolved from users join");
        assertEquals("Bob Smith", tx.getReceiverName(), "Receiver name must be resolved from users join");

        // Find by idempotency key
        Optional<Transaction> byKey = dao.findByIdempotencyKey("idem-tx-42");
        assertTrue(byKey.isPresent(), "Transaction must be found by idempotency key");
        assertEquals("42", byKey.get().getTransactionId(), "Transaction ID must match");
    }

    private static void testMockTransactionQueryByAccountAndUser() {
        Map<String, Object> txRow = createMockTransactionRow(42L, 10L, 20L, "TRANSFER", new BigDecimal("1200.00"),
                "SUCCESS", "idem-tx-42", "Office equipment", 101L, "Alice Morgan", 102L, "Bob Smith");

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(txRow));
        JdbcTransactionDao dao = new JdbcTransactionDao(env.getSupplier());

        // Find by account ID
        List<Transaction> byAcc = dao.findByAccountId("10");
        assertEquals(1, byAcc.size(), "Must find 1 transaction for account ID 10");

        // Find by sender account ID
        List<Transaction> bySender = dao.findBySenderAccountId("10");
        assertEquals(1, bySender.size(), "Must find 1 transaction for sender account ID 10");

        // Find by user ID
        List<Transaction> byUser = dao.findByUserId("101");
        assertEquals(1, byUser.size(), "Must find 1 transaction for user ID 101");
    }

    private static void testTransactionReferenceNumber() {
        Map<String, Object> txRow = createMockTransactionRow(42L, 10L, 20L, "TRANSFER", new BigDecimal("1200.00"),
                "SUCCESS", "idem-tx-42", "Office equipment", 101L, "Alice Morgan", 102L, "Bob Smith");

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(txRow));
        JdbcTransactionDao dao = new JdbcTransactionDao(env.getSupplier());

        // Test deterministic synthesis and lookup
        Optional<Transaction> byRef = dao.findByReferenceNumber("FTX-00000042");
        assertTrue(byRef.isPresent(), "Must resolve transaction via reference number FTX-00000042");
        assertEquals("42", byRef.get().getTransactionId(), "Resolved transaction ID must be 42");
        assertEquals("FTX-00000042", byRef.get().getReferenceNumber(), "Reference number format must match");

        // Invalid reference numbers
        assertFalse(dao.findByReferenceNumber("INVALID-REF").isPresent(), "Non-FTX prefix must return empty");
        assertFalse(dao.findByReferenceNumber("FTX-NOTANUMBER").isPresent(), "Malformed number must return empty");
        assertFalse(dao.findByReferenceNumber(null).isPresent(), "Null reference number must return empty");
    }

    private static void testDepositPreservation() {
        // Deposit: sender_account_id is NULL, receiver_account_id is 20
        Map<String, Object> depositRow = createMockTransactionRow(101L, null, 20L, "DEPOSIT", new BigDecimal("5000.00"),
                "SUCCESS", "idem-dep-101", "Cash Deposit", null, null, 102L, "Bob Smith");

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(depositRow));
        JdbcTransactionDao dao = new JdbcTransactionDao(env.getSupplier());

        Optional<Transaction> depositOpt = dao.findById("101");
        assertTrue(depositOpt.isPresent(), "Deposit transaction must not be lost by LEFT JOIN");
        Transaction deposit = depositOpt.get();
        assertEquals(null, deposit.getSenderAccountId(), "Sender account ID must be null for deposit");
        assertEquals("20", deposit.getReceiverAccountId(), "Receiver account ID must be 20");
        assertEquals(TransactionType.DEPOSIT, deposit.getType(), "Type must be DEPOSIT");
        assertEquals(TransactionCategory.DEPOSIT, deposit.getCategory(), "Category must be DEPOSIT");
        assertEquals(new BigDecimal("5000.00"), deposit.getAmount(), "Deposit amount must match");
    }

    private static void testWithdrawalPreservation() {
        // Withdrawal: receiver_account_id is NULL, sender_account_id is 10
        Map<String, Object> withdrawalRow = createMockTransactionRow(102L, 10L, null, "WITHDRAWAL", new BigDecimal("2000.00"),
                "SUCCESS", "idem-wth-102", "ATM Withdrawal", 101L, "Alice Morgan", null, null);

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(withdrawalRow));
        JdbcTransactionDao dao = new JdbcTransactionDao(env.getSupplier());

        Optional<Transaction> withdrawalOpt = dao.findById("102");
        assertTrue(withdrawalOpt.isPresent(), "Withdrawal transaction must not be lost by LEFT JOIN");
        Transaction withdrawal = withdrawalOpt.get();
        assertEquals("10", withdrawal.getSenderAccountId(), "Sender account ID must be 10");
        assertEquals(null, withdrawal.getReceiverAccountId(), "Receiver account ID must be null for withdrawal");
        assertEquals(TransactionType.WITHDRAWAL, withdrawal.getType(), "Type must be WITHDRAWAL");
        assertEquals(TransactionCategory.WITHDRAWAL, withdrawal.getCategory(), "Category must be WITHDRAWAL");
        assertEquals(new BigDecimal("2000.00"), withdrawal.getAmount(), "Withdrawal amount must match");
    }

    private static void testMockPaymentRequestSaveAndQuery() {
        Map<String, Object> reqRow = new HashMap<>();
        reqRow.put("request_id", 301L);
        reqRow.put("requester_account_id", 10L);
        reqRow.put("payer_account_id", 20L);
        reqRow.put("amount", new BigDecimal("450.00"));
        reqRow.put("status", "PENDING");
        reqRow.put("expires_at", Timestamp.valueOf(LocalDateTime.now().plusDays(3)));
        reqRow.put("settled_transaction_id", null);
        reqRow.put("created_at", Timestamp.valueOf(LocalDateTime.now().minusHours(2)));

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(reqRow));
        JdbcPaymentRequestDao dao = new JdbcPaymentRequestDao(env.getSupplier());

        // Save
        PaymentRequest req = new PaymentRequest("10", "20", new BigDecimal("450.00"), LocalDateTime.now().plusDays(3));
        dao.save(req);
        assertEquals(1, env.getExecutedStatements().size(), "Save statement must execute");
        assertTrue(env.getExecutedStatements().get(0).contains("INSERT INTO payment_requests"), "Must insert into payment_requests");

        // Query by ID
        Optional<PaymentRequest> byId = dao.findById("301");
        assertTrue(byId.isPresent(), "Payment request must be found by ID");
        PaymentRequest retrieved = byId.get();
        assertEquals("301", retrieved.getRequestId(), "Request ID must match");
        assertEquals("10", retrieved.getRequesterAccountId(), "Requester account ID must match");
        assertEquals("20", retrieved.getPayerAccountId(), "Payer account ID must match");
        assertEquals(new BigDecimal("450.00"), retrieved.getAmount(), "Amount must match");
        assertEquals("PENDING", retrieved.getStatus(), "Status must be PENDING");
        assertTrue(retrieved.isPending(), "isPending() must return true");
        assertEquals(null, retrieved.getSettledTransactionId(), "settled_transaction_id must be null");
    }

    private static void testMockPaymentRequestQueries() {
        Map<String, Object> reqRow = new HashMap<>();
        reqRow.put("request_id", 301L);
        reqRow.put("requester_account_id", 10L);
        reqRow.put("payer_account_id", 20L);
        reqRow.put("amount", new BigDecimal("450.00"));
        reqRow.put("status", "PENDING");
        reqRow.put("expires_at", Timestamp.valueOf(LocalDateTime.now().plusDays(3)));
        reqRow.put("settled_transaction_id", null);
        reqRow.put("created_at", Timestamp.valueOf(LocalDateTime.now().minusHours(2)));

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(reqRow));
        JdbcPaymentRequestDao dao = new JdbcPaymentRequestDao(env.getSupplier());

        // Find by requester account
        List<PaymentRequest> byRequester = dao.findByRequesterAccountId("10");
        assertEquals(1, byRequester.size(), "Must find 1 request for requester account 10");

        // Find by payer account
        List<PaymentRequest> byPayer = dao.findByPayerAccountId("20");
        assertEquals(1, byPayer.size(), "Must find 1 request for payer account 20");

        // Find by general account
        List<PaymentRequest> byAccount = dao.findByAccountId("10");
        assertEquals(1, byAccount.size(), "Must find 1 request for account 10");
    }

    private static void testMockPaymentRequestUpdate() {
        MockEnvironment env = new MockEnvironment();
        JdbcPaymentRequestDao dao = new JdbcPaymentRequestDao(env.getSupplier());

        PaymentRequest req = new PaymentRequest("301", "10", "20", new BigDecimal("450.00"), "PAID", "999",
                LocalDateTime.now().plusDays(3), LocalDateTime.now().minusHours(2));

        dao.update(req);
        assertEquals(1, env.getExecutedStatements().size(), "Update statement must execute");
        String sql = env.getExecutedStatements().get(0);
        assertTrue(sql.contains("UPDATE payment_requests SET status = ?, settled_transaction_id = ?"), "Must update status and settled transaction ID");
    }

    private static void testMockSpendingLimitSaveAndQuery() {
        Map<String, Object> limitRow = new HashMap<>();
        limitRow.put("limit_id", 501L);
        limitRow.put("account_id", 10L);
        limitRow.put("period_type", "MONTHLY");
        limitRow.put("limit_amount", new BigDecimal("30000.00"));
        limitRow.put("updated_at", Timestamp.valueOf(LocalDateTime.now()));
        limitRow.put("user_id", 101L);

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(limitRow));
        JdbcSpendingLimitDao dao = new JdbcSpendingLimitDao(env.getSupplier());

        // Save
        SpendingLimit limit = new SpendingLimit(null, "10", null, SpendingLimitType.MONTHLY, new BigDecimal("30000.00"), LocalDateTime.now());
        dao.save(limit);
        assertEquals(1, env.getExecutedStatements().size(), "Save statement must execute");
        String sql = env.getExecutedStatements().get(0);
        assertTrue(sql.contains("INSERT INTO spending_limits"), "Must insert into spending_limits");
        assertFalse(sql.contains("created_at"), "SQL must not reference nonexistent created_at column");

        // Query by ID
        Optional<SpendingLimit> byId = dao.findById("501");
        assertTrue(byId.isPresent(), "Spending limit must be found by ID");
        SpendingLimit retrieved = byId.get();
        assertEquals("501", retrieved.getLimitId(), "Limit ID must match");
        assertEquals("10", retrieved.getAccountId(), "Account ID must match");
        assertEquals(SpendingLimitType.MONTHLY, retrieved.getLimitType(), "Limit type must be MONTHLY");
        assertEquals(new BigDecimal("30000.00"), retrieved.getLimitAmount(), "Limit amount must match");

        // Query by account ID and type
        Optional<SpendingLimit> byAccAndType = dao.findByAccountIdAndType("10", SpendingLimitType.MONTHLY);
        assertTrue(byAccAndType.isPresent(), "Limit must be found by account ID and type");
    }

    private static void testMockSpendingLimitJoinedUserQuery() {
        Map<String, Object> limitRow = new HashMap<>();
        limitRow.put("limit_id", 501L);
        limitRow.put("account_id", 10L);
        limitRow.put("period_type", "DAILY");
        limitRow.put("limit_amount", new BigDecimal("5000.00"));
        limitRow.put("updated_at", Timestamp.valueOf(LocalDateTime.now()));
        limitRow.put("user_id", 101L);

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(limitRow));
        JdbcSpendingLimitDao dao = new JdbcSpendingLimitDao(env.getSupplier());

        // Query by user ID and type (joined with accounts)
        Optional<SpendingLimit> byUserAndType = dao.findByUserIdAndType("101", SpendingLimitType.DAILY);
        assertTrue(byUserAndType.isPresent(), "Limit must be resolved via user_id join");
        SpendingLimit limit = byUserAndType.get();
        assertEquals("501", limit.getLimitId(), "Limit ID must match");
        assertEquals("10", limit.getAccountId(), "Account ID must match");
        assertEquals("101", limit.getUserId(), "User ID must match joined value");
        assertEquals(SpendingLimitType.DAILY, limit.getLimitType(), "Type must be DAILY");

        // Query all limits for user
        List<SpendingLimit> userLimits = dao.findByUserId("101");
        assertEquals(1, userLimits.size(), "Must find 1 spending limit for user 101");
    }

    private static void testMockSpendingLimitUpdate() {
        MockEnvironment env = new MockEnvironment();
        JdbcSpendingLimitDao dao = new JdbcSpendingLimitDao(env.getSupplier());

        SpendingLimit limit = new SpendingLimit("501", "10", "101", SpendingLimitType.MONTHLY, new BigDecimal("45000.00"), LocalDateTime.now());
        dao.update(limit);

        assertEquals(1, env.getExecutedStatements().size(), "Update statement must execute");
        assertTrue(env.getExecutedStatements().get(0).contains("UPDATE spending_limits SET limit_amount = ?, updated_at = ? WHERE limit_id = ?"),
                "Must update limit_amount and updated_at");
    }

    private static void testSpendingAlerts() {
        Map<String, Object> alertRow = new HashMap<>();
        alertRow.put("alert_id", 701L);
        alertRow.put("user_id", 101L);
        alertRow.put("limit_type", "MONTHLY");
        alertRow.put("threshold_percent", 80);
        alertRow.put("current_spent", new BigDecimal("24000.00"));
        alertRow.put("limit_amount", new BigDecimal("30000.00"));
        alertRow.put("alert_message", "80% limit reached");
        alertRow.put("period_identifier", "2026-11");
        alertRow.put("created_at", Timestamp.valueOf(LocalDateTime.now()));

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(alertRow));
        JdbcSpendingLimitDao dao = new JdbcSpendingLimitDao(env.getSupplier());

        SpendingAlert alert = new SpendingAlert(null, "101", SpendingLimitType.MONTHLY,
                80, new BigDecimal("24000.00"), new BigDecimal("30000.00"), "80% limit reached",
                LocalDateTime.now(), "2026-11");

        dao.saveAlert(alert);
        assertEquals(1, env.getExecutedStatements().size(), "INSERT INTO spending_alerts must execute");
        assertTrue(env.getExecutedStatements().get(0).contains("INSERT INTO spending_alerts"),
                "Alert must persist to spending_alerts table");

        List<SpendingAlert> userAlerts = dao.findAlertsByUserId("101");
        assertEquals(1, userAlerts.size(), "Must return 1 alert for user 101");
        assertEquals(80, userAlerts.get(0).getThresholdPercent(), "Threshold percent must be 80");
        assertEquals("701", userAlerts.get(0).getAlertId(), "Alert ID must map from DB");

        assertTrue(dao.hasAlertBeenIssued("101", SpendingLimitType.MONTHLY, 80, "2026-11"),
                "hasAlertBeenIssued must query spending_alerts and return true when row exists");

        env.setQueryResults(Collections.emptyList());
        assertFalse(dao.hasAlertBeenIssued("101", SpendingLimitType.MONTHLY, 90, "2026-11"),
                "hasAlertBeenIssued must return false when no row matches");
    }

    private static void testInMemoryDataStorePhase2E() {
        InMemoryDataStore ds = InMemoryDataStore.getInstance();
        TransactionDao txDao = ds.getTransactionDao();
        PaymentRequestDao prDao = ds.getPaymentRequestDao();
        SpendingLimitDao slDao = ds.getSpendingLimitDao();

        assertNotNull(txDao, "InMemory TransactionDao must be non-null");
        assertNotNull(prDao, "InMemory PaymentRequestDao must be non-null");
        assertNotNull(slDao, "InMemory SpendingLimitDao must be non-null");

        // Verify basic in-memory operations preserve working state
        List<Transaction> allTx = txDao.findAll();
        assertNotNull(allTx, "findAll() transactions must return a non-null list");
    }

    private static void testMockContactDao() {
        Map<String, Object> row = new HashMap<>();
        row.put("contact_id", 11L);
        row.put("owner_user_id", 101L);
        row.put("contact_user_id", 102L);
        row.put("name", "Priya Sharma");
        row.put("mobile_number", "9876543211");
        row.put("payment_id", "priya@fintrack.com");
        row.put("avatar_color", "#087F5B");

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(row));
        JdbcContactDao dao = new JdbcContactDao(env.getSupplier());

        Contact c = new Contact(null, "101", "102", "Priya Sharma", "9876543211", "priya@fintrack.com", "#087F5B");
        dao.save(c);
        assertTrue(env.getExecutedStatements().get(0).contains("INSERT INTO contacts"), "Must insert into contacts");

        List<Contact> list = dao.findByOwnerUserId("101");
        assertEquals(1, list.size(), "Must find 1 contact");
        assertEquals("11", list.get(0).getContactId(), "Contact ID must match");
        assertEquals("Priya Sharma", list.get(0).getName(), "Contact name must match");

        dao.delete("11");
        assertTrue(env.getExecutedStatements().get(2).contains("DELETE FROM contacts"), "Must delete contact");
    }

    private static void testMockChatDao() {
        Map<String, Object> row = new HashMap<>();
        row.put("message_id", 21L);
        row.put("sender_user_id", 101L);
        row.put("receiver_user_id", 102L);
        row.put("message_text", "Dinner split");
        row.put("is_payment_request", true);
        row.put("request_amount", new BigDecimal("350.00"));
        row.put("request_status", "PENDING");
        row.put("reference_number", null);
        row.put("created_at", Timestamp.valueOf(LocalDateTime.now()));

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(row));
        JdbcChatDao dao = new JdbcChatDao(env.getSupplier());

        ChatMessage msg = new ChatMessage(null, "101", "102", "Dinner split",
                LocalDateTime.now(), true, new BigDecimal("350.00"), "PENDING", null);
        dao.save(msg);
        assertTrue(env.getExecutedStatements().get(0).contains("INSERT INTO chat_messages"), "Must insert into chat_messages");

        List<ChatMessage> convo = dao.findConversation("101", "102");
        assertEquals(1, convo.size(), "Must load conversation message");
        assertTrue(convo.get(0).isPaymentRequest(), "Must map is_payment_request boolean");
        assertEquals(new BigDecimal("350.00"), convo.get(0).getRequestAmount(), "Request amount must match");

        ChatMessage updated = new ChatMessage("21", "101", "102", "Dinner split",
                LocalDateTime.now(), true, new BigDecimal("350.00"), "PAID", "FTX-00000042");
        dao.update(updated);
        assertTrue(env.getExecutedStatements().get(2).contains("UPDATE chat_messages"), "Must update chat_messages");
    }

    private static void testMockBudgetDao() {
        Map<String, Object> row = new HashMap<>();
        row.put("budget_id", 31L);
        row.put("user_id", 101L);
        row.put("category", "FOOD");
        row.put("allocated_amount", new BigDecimal("6000.00"));
        row.put("period", "2026-12");

        MockEnvironment env = new MockEnvironment();
        env.setQueryResults(Collections.singletonList(row));
        JdbcBudgetDao dao = new JdbcBudgetDao(env.getSupplier());

        Budget b = new Budget(null, "101", TransactionCategory.FOOD, new BigDecimal("6000.00"), "2026-12");
        dao.save(b);
        assertTrue(env.getExecutedStatements().get(0).contains("INSERT INTO budgets"), "Must insert into budgets");

        List<Budget> list = dao.findByUserIdAndPeriod("101", "2026-12");
        assertEquals(1, list.size(), "Must return 1 budget");
        assertEquals(TransactionCategory.FOOD, list.get(0).getCategory(), "Category must be FOOD");
        assertEquals(new BigDecimal("6000.00"), list.get(0).getAllocatedAmount(), "Amount must match");

        Budget updated = new Budget("31", "101", TransactionCategory.FOOD, new BigDecimal("7500.00"), "2026-12");
        dao.update(updated);
        assertTrue(env.getExecutedStatements().get(2).contains("UPDATE budgets"), "Must update budgets");
    }

    // --- HELPER METHODS ---

    private static Map<String, Object> createMockTransactionRow(Long txId, Long senderAccountId, Long receiverAccountId,
                                                                String txType, BigDecimal amount, String status,
                                                                String idempotencyKey, String description,
                                                                Long senderUserId, String senderName,
                                                                Long receiverUserId, String receiverName) {
        Map<String, Object> row = new HashMap<>();
        row.put("transaction_id", txId);
        row.put("sender_account_id", senderAccountId);
        row.put("receiver_account_id", receiverAccountId);
        row.put("transaction_type", txType);
        row.put("amount", amount);
        row.put("status", status);
        row.put("idempotency_key", idempotencyKey);
        row.put("description", description);
        row.put("created_at", Timestamp.valueOf(LocalDateTime.now().minusHours(1)));
        row.put("completed_at", "SUCCESS".equalsIgnoreCase(status) ? Timestamp.valueOf(LocalDateTime.now().minusHours(1)) : null);
        row.put("sender_user_id", senderUserId);
        row.put("sender_name", senderName);
        row.put("receiver_user_id", receiverUserId);
        row.put("receiver_name", receiverName);
        return row;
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

    private static void assertThrows(Class<? extends Throwable> expectedType, Runnable executable, String message) {
        try {
            executable.run();
            throw new AssertionError("Expected exception " + expectedType.getName() + " was not thrown: " + message);
        } catch (Throwable actual) {
            if (!expectedType.isInstance(actual)) {
                throw new AssertionError("Unexpected exception thrown. Expected: " + expectedType.getName() +
                        ", Actual: " + actual.getClass().getName() + " (" + actual.getMessage() + ") - " + message, actual);
            }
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

        List<String> getExecutedStatements() {
            return executedStatements;
        }

        ConnectionSupplier getSupplier() {
            return () -> (Connection) Proxy.newProxyInstance(
                    JdbcPhase2ETestSuite.class.getClassLoader(),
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
                    JdbcPhase2ETestSuite.class.getClassLoader(),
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
                    JdbcPhase2ETestSuite.class.getClassLoader(),
                    new Class[]{ResultSet.class},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("next".equals(name)) {
                            cursor[0]++;
                            return cursor[0] < rows.size();
                        }
                        if ("close".equals(name)) return null;
                        if ("wasNull".equals(name)) {
                            return wasNull[0];
                        }

                        if (cursor[0] < 0 || cursor[0] >= rows.size()) {
                            throw new SQLException("Cursor out of bounds: " + cursor[0]);
                        }
                        Map<String, Object> currentRow = rows.get(cursor[0]);
                        Object col = args[0];

                        // Lookup by exact key, case-insensitive string, or numeric index
                        Object value = currentRow.get(col);
                        if (value == null && col instanceof String) {
                            String colStr = (String) col;
                            for (Map.Entry<String, Object> entry : currentRow.entrySet()) {
                                if (entry.getKey().equalsIgnoreCase(colStr)) {
                                    value = entry.getValue();
                                    break;
                                }
                            }
                        } else if (value == null && col instanceof Integer) {
                            value = currentRow.get(col.toString());
                            if (value == null && !currentRow.isEmpty()) {
                                value = currentRow.values().iterator().next();
                            }
                        }

                        wasNull[0] = (value == null);

                        if ("getLong".equals(name)) {
                            if (value == null) return 0L;
                            if (value instanceof Number) return ((Number) value).longValue();
                            return Long.parseLong(value.toString());
                        }
                        if ("getInt".equals(name)) {
                            if (value == null) return 0;
                            if (value instanceof Number) return ((Number) value).intValue();
                            return Integer.parseInt(value.toString());
                        }
                        if ("getBoolean".equals(name)) {
                            if (value == null) return false;
                            if (value instanceof Boolean) return (Boolean) value;
                            if (value instanceof Number) return ((Number) value).intValue() != 0;
                            return Boolean.parseBoolean(value.toString());
                        }
                        if ("getString".equals(name)) {
                            return value != null ? value.toString() : null;
                        }
                        if ("getBigDecimal".equals(name)) {
                            if (value == null) return null;
                            if (value instanceof BigDecimal) return (BigDecimal) value;
                            return new BigDecimal(value.toString());
                        }
                        if ("getTimestamp".equals(name)) {
                            if (value == null) return null;
                            if (value instanceof Timestamp) return (Timestamp) value;
                            if (value instanceof LocalDateTime) return Timestamp.valueOf((LocalDateTime) value);
                            return null;
                        }
                        if ("getObject".equals(name)) {
                            return value;
                        }
                        return null;
                    }
            );
        }
    }
}
