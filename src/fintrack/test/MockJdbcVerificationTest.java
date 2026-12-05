package fintrack.test;

import fintrack.dao.jdbc.ConnectionSupplier;
import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.model.Account;
import fintrack.model.User;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Mocked / Unit-Test Verification for JdbcUserDao and JdbcAccountDao.
 * Simulates MySQL fintrack_new database responses to rigorously verify
 * query execution, column mapping, ID conversion, and consistency.
 */
public class MockJdbcVerificationTest {

    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK PHASE 2B MOCKED / UNIT-TEST AUDIT     ");
        System.out.println("  Simulating Live fintrack_new Table Schemas     ");
        System.out.println("==================================================");

        runTest("Mock Verification 1: JdbcUserDao.findByEmail() & Column Mapping", MockJdbcVerificationTest::testFindByEmailMock);
        runTest("Mock Verification 2: JdbcAccountDao.findByUserId() & Column Mapping", MockJdbcVerificationTest::testFindByUserIdMock);
        runTest("Mock Verification 3: JdbcAccountDao.findByAccountNumber() & Consistency", MockJdbcVerificationTest::testFindByAccountNumberMock);
        runTest("Mock Verification 4: Empty Database Graceful Handling (Optional.empty)", MockJdbcVerificationTest::testEmptyDatabaseHandlingMock);

        System.out.println("==================================================");
        System.out.println("MOCK TEST RUN SUMMARY: " + testsPassed + " Passed, " + testsFailed + " Failed.");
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

    private static void testFindByEmailMock() {
        Map<String, Object> userRow = new HashMap<>();
        userRow.put("user_id", 101L);
        userRow.put("full_name", "Sarah Connor");
        userRow.put("email", "sarah@fintrack.com");
        userRow.put("phone", "9876500001");
        userRow.put("password_hash", "c2VjdXJlX2hhc2hfdmFsdWU=");
        userRow.put("password_salt", new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16});
        userRow.put("password_algorithm", "PBKDF2WithHmacSHA256");
        userRow.put("password_iterations", 600000);
        userRow.put("account_status", "ACTIVE");
        userRow.put("password_changed_at", Timestamp.valueOf(LocalDateTime.now().minusDays(10)));
        userRow.put("created_at", Timestamp.valueOf(LocalDateTime.now().minusMonths(1)));

        ConnectionSupplier supplier = createMockSupplier(Collections.singletonList(userRow));
        JdbcUserDao userDao = new JdbcUserDao(supplier);

        Optional<User> userOpt = userDao.findByEmail("sarah@fintrack.com");
        assertTrue(userOpt.isPresent(), "User must be retrieved via mock findByEmail");
        User user = userOpt.get();

        assertEquals("101", user.getUserId(), "User ID must be converted from BIGINT 101L to String '101'");
        assertEquals("Sarah Connor", user.getFullName(), "Full name must match");
        assertEquals("sarah@fintrack.com", user.getEmail(), "Email must match");
        assertEquals("9876500001", user.getPhone(), "Phone must match");
        assertEquals("ACTIVE", user.getAccountStatus(), "Account status must match");
        assertEquals("PBKDF2WithHmacSHA256", user.getPasswordAlgorithm(), "Algorithm must match");
        assertEquals(600000, user.getPasswordIterations(), "Iterations must match 600000");
        assertEquals(16, user.getPasswordSalt().length, "Binary salt must have 16 bytes");
    }

    private static void testFindByUserIdMock() {
        Map<String, Object> accountRow = new HashMap<>();
        accountRow.put("account_id", 501L);
        accountRow.put("user_id", 101L);
        accountRow.put("account_number", "FT-99001");
        accountRow.put("balance", new BigDecimal("45250.75"));
        accountRow.put("currency", "INR");
        accountRow.put("created_at", Timestamp.valueOf(LocalDateTime.now().minusMonths(1)));

        ConnectionSupplier supplier = createMockSupplier(Collections.singletonList(accountRow));
        JdbcAccountDao accountDao = new JdbcAccountDao(supplier);

        Optional<Account> accountOpt = accountDao.findByUserId("101");
        assertTrue(accountOpt.isPresent(), "Account must be retrieved via mock findByUserId('101')");
        Account acc = accountOpt.get();

        assertEquals("501", acc.getAccountId(), "Account ID must be converted from BIGINT 501L to String '501'");
        assertEquals("101", acc.getUserId(), "User ID must match '101'");
        assertEquals("FT-99001", acc.getAccountNumber(), "Account number must match 'FT-99001'");
        assertEquals(new BigDecimal("45250.75"), acc.getBalance(), "Balance must match 45250.75");
        assertEquals("INR", acc.getCurrency(), "Currency must match 'INR'");
        assertNotNull(acc.getCreatedAt(), "CreatedAt timestamp must be populated");
    }

    private static void testFindByAccountNumberMock() {
        Map<String, Object> accountRow = new HashMap<>();
        accountRow.put("account_id", 501L);
        accountRow.put("user_id", 101L);
        accountRow.put("account_number", "FT-99001");
        accountRow.put("balance", new BigDecimal("45250.75"));
        accountRow.put("currency", "INR");
        accountRow.put("created_at", Timestamp.valueOf(LocalDateTime.now().minusMonths(1)));

        ConnectionSupplier supplier = createMockSupplier(Collections.singletonList(accountRow));
        JdbcAccountDao accountDao = new JdbcAccountDao(supplier);

        Optional<Account> accountOpt = accountDao.findByAccountNumber("FT-99001");
        assertTrue(accountOpt.isPresent(), "Account must be retrieved via mock findByAccountNumber('FT-99001')");
        Account acc = accountOpt.get();

        assertEquals("501", acc.getAccountId(), "Account ID must match '501'");
        assertEquals("101", acc.getUserId(), "User ID must match '101'");
        assertEquals("FT-99001", acc.getAccountNumber(), "Account number must match 'FT-99001'");
        assertEquals(new BigDecimal("45250.75"), acc.getBalance(), "Balance must match");
        assertEquals("INR", acc.getCurrency(), "Currency must match");
    }

    private static void testEmptyDatabaseHandlingMock() {
        ConnectionSupplier emptySupplier = createMockSupplier(Collections.emptyList());
        JdbcUserDao userDao = new JdbcUserDao(emptySupplier);
        JdbcAccountDao accountDao = new JdbcAccountDao(emptySupplier);

        Optional<User> userOpt = userDao.findByEmail("nonexistent@fintrack.com");
        assertTrue(userOpt.isEmpty(), "Empty database query must return Optional.empty()");

        Optional<Account> accountByUser = accountDao.findByUserId("999");
        assertTrue(accountByUser.isEmpty(), "Empty database account query by user must return Optional.empty()");

        Optional<Account> accountByNum = accountDao.findByAccountNumber("FT-NONEXISTENT");
        assertTrue(accountByNum.isEmpty(), "Empty database account query by number must return Optional.empty()");
    }

    // Dynamic Mock Proxy Factory for Connection, PreparedStatement, and ResultSet
    private static ConnectionSupplier createMockSupplier(List<Map<String, Object>> rows) {
        return () -> (Connection) Proxy.newProxyInstance(
                MockJdbcVerificationTest.class.getClassLoader(),
                new Class[]{Connection.class},
                (proxy, method, args) -> {
                    if ("prepareStatement".equals(method.getName())) {
                        return createMockPreparedStatement(rows);
                    }
                    if ("close".equals(method.getName())) {
                        return null;
                    }
                    if ("isClosed".equals(method.getName())) {
                        return false;
                    }
                    return null;
                }
        );
    }

    private static PreparedStatement createMockPreparedStatement(List<Map<String, Object>> rows) {
        return (PreparedStatement) Proxy.newProxyInstance(
                MockJdbcVerificationTest.class.getClassLoader(),
                new Class[]{PreparedStatement.class},
                (proxy, method, args) -> {
                    if ("executeQuery".equals(method.getName())) {
                        return createMockResultSet(rows);
                    }
                    if ("close".equals(method.getName())) {
                        return null;
                    }
                    if ("setLong".equals(method.getName()) || "setString".equals(method.getName()) ||
                        "setNull".equals(method.getName()) || "setBigDecimal".equals(method.getName()) ||
                        "setTimestamp".equals(method.getName()) || "setBytes".equals(method.getName()) ||
                        "setInt".equals(method.getName())) {
                        return null;
                    }
                    return null;
                }
        );
    }

    private static ResultSet createMockResultSet(List<Map<String, Object>> rows) {
        final int[] cursor = {-1};
        final boolean[] lastWasNull = {false};

        return (ResultSet) Proxy.newProxyInstance(
                MockJdbcVerificationTest.class.getClassLoader(),
                new Class[]{ResultSet.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("next".equals(name)) {
                        cursor[0]++;
                        return cursor[0] < rows.size();
                    }
                    if ("close".equals(name)) {
                        return null;
                    }
                    if ("wasNull".equals(name)) {
                        return lastWasNull[0];
                    }

                    if (cursor[0] < 0 || cursor[0] >= rows.size()) {
                        throw new SQLException("Cursor out of bounds");
                    }
                    Map<String, Object> currentRow = rows.get(cursor[0]);

                    if ("getString".equals(name) && args.length == 1 && args[0] instanceof String) {
                        Object val = currentRow.get(args[0]);
                        lastWasNull[0] = (val == null);
                        return val != null ? String.valueOf(val) : null;
                    }
                    if ("getLong".equals(name) && args.length == 1 && args[0] instanceof String) {
                        Object val = currentRow.get(args[0]);
                        lastWasNull[0] = (val == null);
                        if (val instanceof Number) return ((Number) val).longValue();
                        return 0L;
                    }
                    if ("getInt".equals(name) && args.length == 1 && args[0] instanceof String) {
                        Object val = currentRow.get(args[0]);
                        lastWasNull[0] = (val == null);
                        if (val instanceof Number) return ((Number) val).intValue();
                        return 0;
                    }
                    if ("getBigDecimal".equals(name) && args.length == 1 && args[0] instanceof String) {
                        Object val = currentRow.get(args[0]);
                        lastWasNull[0] = (val == null);
                        if (val instanceof BigDecimal) return (BigDecimal) val;
                        return null;
                    }
                    if ("getBytes".equals(name) && args.length == 1 && args[0] instanceof String) {
                        Object val = currentRow.get(args[0]);
                        lastWasNull[0] = (val == null);
                        if (val instanceof byte[]) return (byte[]) val;
                        return null;
                    }
                    if ("getTimestamp".equals(name) && args.length == 1 && args[0] instanceof String) {
                        Object val = currentRow.get(args[0]);
                        lastWasNull[0] = (val == null);
                        if (val instanceof Timestamp) return (Timestamp) val;
                        return null;
                    }
                    return null;
                }
        );
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Assertion Failed: " + msg);
    }

    private static void assertEquals(Object exp, Object act, String msg) {
        if (exp == null && act == null) return;
        if (exp != null && exp.equals(act)) return;
        throw new AssertionError("Assertion Failed: " + msg + " (Expected: " + exp + ", Actual: " + act + ")");
    }

    private static void assertNotNull(Object obj, String msg) {
        if (obj == null) throw new AssertionError("Assertion Failed: " + msg);
    }
}

