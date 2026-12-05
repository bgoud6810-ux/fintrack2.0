
package fintrack.test;

import fintrack.dao.jdbc.ConnectionSupplier;
import fintrack.dao.jdbc.JdbcPaymentRequestDao;
import fintrack.dao.jdbc.JdbcSpendingLimitDao;
import fintrack.dao.jdbc.JdbcTransactionDao;
import fintrack.model.PaymentRequest;
import fintrack.model.SpendingLimit;
import fintrack.model.SpendingLimitType;
import fintrack.model.Transaction;
import fintrack.model.TransactionCategory;
import fintrack.model.TransactionType;
import fintrack.util.DatabaseConnection;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public class ControlledLivePhase2ETest {

    private static int passed = 0;
    private static int failed = 0;

    @FunctionalInterface
    private interface TestAction {
        void execute() throws Exception;
    }

    public static void main(String[] args) {

        String suffix = UUID.randomUUID().toString().replace("-", "");
        String email1 = "p2e.a." + suffix + "@fintrack.test";
        String email2 = "p2e.b." + suffix + "@fintrack.test";
        String accountNumber1 = "FT2EA" + suffix.substring(0, 20);
        String accountNumber2 = "FT2EB" + suffix.substring(0, 20);

        String depositKey = "P2E-DEP-" + suffix;
        String withdrawalKey = "P2E-WDR-" + suffix;

        long userId1 = -1;
        long userId2 = -1;
        long accountId1 = -1;
        long accountId2 = -1;

        System.out.println("==================================================");
        System.out.println(" FINTRACK PHASE 2E - CONTROLLED LIVE JDBC TEST");
        System.out.println(" Database: fintrack_new");
        System.out.println(" Mode: Transaction / Guaranteed Rollback");
        System.out.println("==================================================");

        try (Connection conn = DatabaseConnection.getConnection()) {

            // 1. Verify target database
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

            // 2. Begin isolated transaction
            conn.setAutoCommit(false);
            System.out.println("[PASS] Auto-commit disabled.");

            // Prevent DAOs from closing or committing the shared connection.
            Connection sharedProxy = (Connection) Proxy.newProxyInstance(
                    ControlledLivePhase2ETest.class.getClassLoader(),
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

            JdbcTransactionDao transactionDao =
                    new JdbcTransactionDao(supplier);

            JdbcPaymentRequestDao paymentRequestDao =
                    new JdbcPaymentRequestDao(supplier);

            JdbcSpendingLimitDao spendingLimitDao =
                    new JdbcSpendingLimitDao(supplier);

            try {
                // 3. Check unique test identifiers.
                assertCountZero(conn, "users", "email", email1);
                assertCountZero(conn, "users", "email", email2);
                assertCountZero(conn, "accounts", "account_number", accountNumber1);
                assertCountZero(conn, "accounts", "account_number", accountNumber2);

                System.out.println("[PASS] Unique test identifiers verified.");

                // 4. Insert temporary users and accounts.
                userId1 = insertSyntheticUser(conn, email1);
                userId2 = insertSyntheticUser(conn, email2);

                accountId1 = insertSyntheticAccount(
                        conn, userId1, accountNumber1);

                accountId2 = insertSyntheticAccount(
                        conn, userId2, accountNumber2);

                final String acc1 = String.valueOf(accountId1);
                final String acc2 = String.valueOf(accountId2);
                final String uid1 = String.valueOf(userId1);

                System.out.println("[PASS] Two temporary users and accounts created.");

                // 5. Transaction DAO tests.

                Transaction deposit = new Transaction(
                        null,
                        null,
                        acc1,
                        new BigDecimal("1250.00"),
                        TransactionType.DEPOSIT,
                        "Phase 2E controlled deposit",
                        "SUCCESS",
                        depositKey,
                        LocalDateTime.now(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        TransactionCategory.DEPOSIT
                );

                transactionDao.save(deposit);

                long depositId = findTransactionId(conn, depositKey);

                runTest("Transaction: Save and find deposit", () -> {
                    Optional<Transaction> result =
                            transactionDao.findById(String.valueOf(depositId));

                    assertTrue(result.isPresent(), "Deposit must be found.");

                    Transaction saved = result.get();

                    assertEquals(TransactionType.DEPOSIT,
                            saved.getType(), "Deposit type");

                    assertEquals(null,
                            saved.getSenderAccountId(),
                            "Deposit sender must be NULL");

                    assertEquals(acc1,
                            saved.getReceiverAccountId(),
                            "Deposit receiver account");

                    assertEquals(0,
                            new BigDecimal("1250.00").compareTo(saved.getAmount()),
                            "Deposit amount");
                });

                runTest("Transaction: Find by receiver account", () -> {
                    boolean found = transactionDao
                            .findByReceiverAccountId(acc1)
                            .stream()
                            .anyMatch(t -> depositKey.equals(t.getIdempotencyKey()));

                    assertTrue(found, "Deposit must appear in receiver history.");
                });

                Transaction withdrawal = new Transaction(
                        null,
                        acc1,
                        null,
                        new BigDecimal("300.00"),
                        TransactionType.WITHDRAWAL,
                        "Phase 2E controlled withdrawal",
                        "SUCCESS",
                        withdrawalKey,
                        LocalDateTime.now(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        TransactionCategory.WITHDRAWAL
                );

                transactionDao.save(withdrawal);

                long withdrawalId = findTransactionId(conn, withdrawalKey);

                runTest("Transaction: Save and find withdrawal", () -> {
                    Optional<Transaction> result =
                            transactionDao.findById(String.valueOf(withdrawalId));

                    assertTrue(result.isPresent(), "Withdrawal must be found.");

                    Transaction saved = result.get();

                    assertEquals(TransactionType.WITHDRAWAL,
                            saved.getType(), "Withdrawal type");

                    assertEquals(acc1,
                            saved.getSenderAccountId(),
                            "Withdrawal sender account");

                    assertEquals(null,
                            saved.getReceiverAccountId(),
                            "Withdrawal receiver must be NULL");

                    assertEquals(0,
                            new BigDecimal("300.00").compareTo(saved.getAmount()),
                            "Withdrawal amount");
                });

                runTest("Transaction: Find by sender account", () -> {
                    boolean found = transactionDao
                            .findBySenderAccountId(acc1)
                            .stream()
                            .anyMatch(t -> withdrawalKey.equals(t.getIdempotencyKey()));

                    assertTrue(found, "Withdrawal must appear in sender history.");
                });

                // 6. Payment request DAO tests.

                PaymentRequest request = new PaymentRequest(
                        acc1,
                        acc2,
                        new BigDecimal("450.00"),
                        LocalDateTime.now().plusDays(1)
                );

                paymentRequestDao.save(request);

                long requestId = findPaymentRequestId(
                        conn, accountId1, accountId2);

                runTest("Payment request: Save and find", () -> {
                    Optional<PaymentRequest> result =
                            paymentRequestDao.findById(String.valueOf(requestId));

                    assertTrue(result.isPresent(),
                            "Payment request must be found.");

                    PaymentRequest saved = result.get();

                    assertEquals(acc1, saved.getRequesterAccountId(),
                            "Requester account");

                    assertEquals(acc2, saved.getPayerAccountId(),
                            "Payer account");

                    assertEquals("PENDING", saved.getStatus(),
                            "Initial status");

                    assertEquals(0,
                            new BigDecimal("450.00").compareTo(saved.getAmount()),
                            "Payment request amount");
                });

                runTest("Payment request: Find by requester", () -> {
                    boolean found = paymentRequestDao
                            .findByRequesterAccountId(acc1)
                            .stream()
                            .anyMatch(r -> String.valueOf(requestId)
                                    .equals(r.getRequestId()));

                    assertTrue(found,
                            "Request must appear in requester history.");
                });

                PaymentRequest savedRequest = paymentRequestDao
                        .findById(String.valueOf(requestId))
                        .orElseThrow();

                savedRequest.setStatus("REJECTED");
                paymentRequestDao.update(savedRequest);

                runTest("Payment request: Update status", () -> {
                    PaymentRequest updated = paymentRequestDao
                            .findById(String.valueOf(requestId))
                            .orElseThrow();

                    assertEquals("REJECTED", updated.getStatus(),
                            "Updated request status");
                });

                // 7. Spending limit DAO tests.

                SpendingLimit limit = new SpendingLimit(
                        null,
                        acc1,
                        uid1,
                        SpendingLimitType.DAILY,
                        new BigDecimal("500.00"),
                        LocalDateTime.now()
                );

                spendingLimitDao.save(limit);

                long limitId = findSpendingLimitId(
                        conn, accountId1, "DAILY");

                runTest("Spending limit: Save and find", () -> {
                    Optional<SpendingLimit> result =
                            spendingLimitDao.findById(String.valueOf(limitId));

                    assertTrue(result.isPresent(),
                            "Spending limit must be found.");

                    SpendingLimit saved = result.get();

                    assertEquals(SpendingLimitType.DAILY,
                            saved.getLimitType(), "Limit period");

                    assertEquals(acc1, saved.getAccountId(),
                            "Limit account");

                    assertEquals(0,
                            new BigDecimal("500.00").compareTo(
                                    saved.getLimitAmount()),
                            "Limit amount");
                });

                runTest("Spending limit: Find by account and type", () -> {
                    Optional<SpendingLimit> result =
                            spendingLimitDao.findByAccountIdAndType(
                                    acc1, SpendingLimitType.DAILY);

                    assertTrue(result.isPresent(),
                            "Daily limit must be found by account and type.");
                });

                runTest("Spending limit: Find by user", () -> {
                    boolean found = spendingLimitDao
                            .findByUserId(uid1)
                            .stream()
                            .anyMatch(l -> String.valueOf(limitId)
                                    .equals(l.getLimitId()));

                    assertTrue(found,
                            "Limit must be found through account/user join.");
                });

                SpendingLimit savedLimit = spendingLimitDao
                        .findById(String.valueOf(limitId))
                        .orElseThrow();

                savedLimit.setLimitAmount(new BigDecimal("650.00"));
                spendingLimitDao.update(savedLimit);

                runTest("Spending limit: Update amount", () -> {
                    SpendingLimit updated = spendingLimitDao
                            .findById(String.valueOf(limitId))
                            .orElseThrow();

                    assertEquals(0,
                            new BigDecimal("650.00").compareTo(
                                    updated.getLimitAmount()),
                            "Updated limit amount");
                });

            } finally {
                // 8. Guaranteed rollback of test records.
                System.out.println("--------------------------------------------------");
                System.out.println("[ROLLBACK] Rolling back all test records...");

                conn.rollback();
                conn.setAutoCommit(true);

                System.out.println("[PASS] Transaction rollback completed.");
            }

            // 9. Verify only our own test records were removed.
            System.out.println("--------------------------------------------------");
            System.out.println("[POST-CHECK] Checking test identifiers...");

            assertCountZero(conn, "users", "email", email1);
            assertCountZero(conn, "users", "email", email2);

            assertCountZero(conn, "accounts", "account_number", accountNumber1);
            assertCountZero(conn, "accounts", "account_number", accountNumber2);

            assertCountZero(conn, "transactions",
                    "idempotency_key", depositKey);

            assertCountZero(conn, "transactions",
                    "idempotency_key", withdrawalKey);

            // Corrected payment request rollback verification.
            assertCountZero(conn, "payment_requests",
                    "requester_account_id", String.valueOf(accountId1));

            System.out.println("[PASS] Test records were rolled back.");
            System.out.println("[INFO] No DDL or COMMIT operation was performed.");

        } catch (Throwable e) {
            failed++;
            System.err.println("[CRITICAL] Test execution error: "
                    + e.getMessage());
            e.printStackTrace(System.err);
        }

        System.out.println("==================================================");
        System.out.println(" PHASE 2E TEST SUMMARY");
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

            ps.setString(1, "FinTrack Phase 2E Test");
            ps.setString(2, email);
            ps.setNull(3, Types.VARCHAR);
            ps.setString(4, "CONTROLLED_TEST_ONLY_NOT_A_REAL_HASH");
            ps.setBytes(5, new byte[32]);
            ps.setString(6, "TEST_ONLY");
            ps.setInt(7, 1);
            ps.setString(8, "ACTIVE");
            ps.setTimestamp(9, Timestamp.valueOf(LocalDateTime.now()));

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        }

        throw new SQLException("User generated ID was not returned.");
    }

    private static long insertSyntheticAccount(
            Connection conn, long userId, String accountNumber)
            throws SQLException {

        String sql =
                "INSERT INTO accounts " +
                "(user_id, account_number, balance, currency, created_at) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (PreparedStatement ps = conn.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, userId);
            ps.setString(2, accountNumber);
            ps.setBigDecimal(3, new BigDecimal("10000.00"));
            ps.setString(4, "INR");
            ps.setTimestamp(5, Timestamp.valueOf(LocalDateTime.now()));

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        }

        throw new SQLException("Account generated ID was not returned.");
    }

    private static long findTransactionId(
            Connection conn, String key) throws SQLException {

        return findId(conn,
                "SELECT transaction_id FROM transactions WHERE idempotency_key = ?",
                key);
    }

    private static long findPaymentRequestId(
            Connection conn, long requester, long payer)
            throws SQLException {

        String sql =
                "SELECT request_id FROM payment_requests " +
                "WHERE requester_account_id = ? AND payer_account_id = ? " +
                "ORDER BY request_id DESC LIMIT 1";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, requester);
            ps.setLong(2, payer);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        }

        throw new SQLException("Payment request ID not found.");
    }

    private static long findSpendingLimitId(
            Connection conn, long accountId, String period)
            throws SQLException {

        String sql =
                "SELECT limit_id FROM spending_limits " +
                "WHERE account_id = ? AND period_type = ?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, accountId);
            ps.setString(2, period);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        }

        throw new SQLException("Spending limit ID not found.");
    }

    private static long findId(
            Connection conn, String sql, String value)
            throws SQLException {

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, value);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        }

        throw new SQLException("Generated record ID not found.");
    }

    private static void assertCountZero(
            Connection conn, String table, String column, String value)
            throws SQLException {

        String sql =
                "SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ?";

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

    private static void runTest(String name, TestAction action) {
        try {
            action.execute();
            passed++;
            System.out.println("[PASS] " + name);
        } catch (Throwable e) {
            failed++;
            System.err.println("[FAIL] " + name + ": " + e.getMessage());
        }
    }

    private static void assertTrue(boolean condition, String message) {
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
                message + " | Expected: " + expected + " | Actual: " + actual);
    }
}
