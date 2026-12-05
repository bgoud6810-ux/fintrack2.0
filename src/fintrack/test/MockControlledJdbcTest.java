package fintrack.test;

import fintrack.dao.jdbc.ConnectionSupplier;
import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.model.Account;
import fintrack.model.User;
import fintrack.util.PasswordSecurityUtil;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

/**
 * Mocked Validation of the Controlled Transaction Containment Pattern.
 * Simulates a transactional MySQL connection and verifies:
 * 1. Single shared connection across all DAO calls.
 * 2. Unclosable proxy prevents premature closing of transaction.
 * 3. Exact byte-for-byte binary salt validation.
 * 4. Exact DECIMAL(15,2) balance precision validation.
 * 5. Rollback restores table state to 0 rows.
 */
public class MockControlledJdbcTest {

    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  MOCK CONTROLLED TRANSACTION VERIFICATION        ");
        System.out.println("==================================================");

        // State tracking
        final List<Map<String, Object>> userTable = new ArrayList<>();
        final List<Map<String, Object>> accountTable = new ArrayList<>();
        final boolean[] committed = {false};
        final boolean[] rolledBack = {false};
        final boolean[] physicalClosed = {false};

        // Create Mock Connection Proxy
        Connection mockConn = (Connection) Proxy.newProxyInstance(
                MockControlledJdbcTest.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args1) -> {
                    String name = method.getName();
                    if ("rollback".equals(name)) {
                        rolledBack[0] = true;
                        userTable.clear();
                        accountTable.clear();
                        return null;
                    }
                    if ("commit".equals(name)) {
                        committed[0] = true;
                        return null;
                    }
                    if ("close".equals(name)) {
                        physicalClosed[0] = true;
                        return null;
                    }
                    if ("setAutoCommit".equals(name)) {
                        return null;
                    }
                    if ("prepareStatement".equals(name)) {
                        String sql = (String) args1[0];
                        return createMockPreparedStatement(sql, userTable, accountTable);
                    }
                    return null;
                }
        );

        // Wrap in unclosable proxy (identical to ControlledLiveJdbcTest)
        Connection sharedProxy = (Connection) Proxy.newProxyInstance(
                MockControlledJdbcTest.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args1) -> {
                    String name = method.getName();
                    if ("close".equals(name)) {
                        return null; // Intercepted: do not close!
                    }
                    if ("commit".equals(name)) {
                        throw new UnsupportedOperationException("DAO cannot commit independently during controlled rollback test.");
                    }
                    return method.invoke(mockConn, args1);
                }
        );

        ConnectionSupplier sharedSupplier = () -> sharedProxy;
        JdbcUserDao userDao = new JdbcUserDao(sharedSupplier);
        JdbcAccountDao accountDao = new JdbcAccountDao(sharedSupplier);

        byte[] syntheticSalt = PasswordSecurityUtil.generateSalt();
        String syntheticHash = "hash1234567890abcdef";
        String testEmail = "audit.test@fintrack.local";
        String testPhone = "9999900001";
        String testAccountNumber = "FT-VERIFY-001";
        BigDecimal testBalance = new BigDecimal("25450.75");
        String testCurrency = "INR";

        // Pre-check
        assertEquals(0, userTable.size(), "Initial users count must be 0");
        assertEquals(0, accountTable.size(), "Initial accounts count must be 0");

        // Insert synthetic records into mock transaction
        Map<String, Object> uRow = new HashMap<>();
        uRow.put("user_id", 1L);
        uRow.put("full_name", "FinTrack Verification User");
        uRow.put("email", testEmail);
        uRow.put("phone", testPhone);
        uRow.put("password_hash", syntheticHash);
        uRow.put("password_salt", syntheticSalt);
        uRow.put("password_algorithm", "PBKDF2WithHmacSHA256");
        uRow.put("password_iterations", 600000);
        uRow.put("account_status", "ACTIVE");
        uRow.put("password_changed_at", null);
        uRow.put("created_at", new Timestamp(System.currentTimeMillis()));
        userTable.add(uRow);

        Map<String, Object> aRow = new HashMap<>();
        aRow.put("account_id", 1L);
        aRow.put("user_id", 1L);
        aRow.put("account_number", testAccountNumber);
        aRow.put("balance", testBalance);
        aRow.put("currency", testCurrency);
        aRow.put("created_at", new Timestamp(System.currentTimeMillis()));
        accountTable.add(aRow);

        // Run DAO retrieval tests
        runTest("Mock DAO Test 1: JdbcUserDao.findByEmail() & Byte-for-byte Salt Match", () -> {
            Optional<User> uOpt = userDao.findByEmail(testEmail);
            assertTrue(uOpt.isPresent(), "User must be found");
            User u = uOpt.get();
            assertEquals("1", u.getUserId(), "User ID must match");
            assertEquals(testEmail, u.getEmail(), "Email must match");
            assertEquals("ACTIVE", u.getAccountStatus(), "Status must match");
            assertTrue(Arrays.equals(syntheticSalt, u.getPasswordSalt()), "Salt must match byte-for-byte");
            assertNull(u.getPasswordChangedAt(), "password_changed_at must be null");
        });

        runTest("Mock DAO Test 2: JdbcAccountDao.findByUserId() & Exact Decimal Balance Match", () -> {
            Optional<Account> accOpt = accountDao.findByUserId("1");
            assertTrue(accOpt.isPresent(), "Account must be found");
            Account acc = accOpt.get();
            assertEquals("1", acc.getAccountId(), "Account ID must match");
            assertEquals("1", acc.getUserId(), "User ID must match");
            assertEquals(testAccountNumber, acc.getAccountNumber(), "Account number must match");
            assertEquals(testCurrency, acc.getCurrency(), "Currency must match 'INR'");
            assertEquals(0, testBalance.compareTo(acc.getBalance()), "Balance must match exact DECIMAL(15,2) value");
        });

        runTest("Mock DAO Test 3: JdbcAccountDao.findByAccountNumber()", () -> {
            Optional<Account> accOpt = accountDao.findByAccountNumber(testAccountNumber);
            assertTrue(accOpt.isPresent(), "Account must be found by account number");
            assertEquals("1", accOpt.get().getAccountId(), "Account ID must match");
        });

        // Test DAO independence from premature close
        assertFalse(physicalClosed[0], "Underlying connection must NOT be closed by DAO operations");
        assertFalse(committed[0], "Underlying transaction must NOT be committed by DAO operations");

        // Rollback
        try {
            mockConn.rollback();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }

        assertTrue(rolledBack[0], "Rollback must be recorded");
        assertEquals(0, userTable.size(), "Users row count after rollback must return to 0");
        assertEquals(0, accountTable.size(), "Accounts row count after rollback must return to 0");

        System.out.println("==================================================");
        System.out.println("TEST SUMMARY: " + testsPassed + " Passed, " + testsFailed + " Failed.");
        System.out.println("==================================================");

        if (testsFailed > 0) {
            System.exit(1);
        }
    }

    private static PreparedStatement createMockPreparedStatement(String sql, List<Map<String, Object>> users, List<Map<String, Object>> accounts) {
        final Object[] boundParam = new Object[10];

        return (PreparedStatement) Proxy.newProxyInstance(
                MockControlledJdbcTest.class.getClassLoader(),
                new Class<?>[]{PreparedStatement.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("close".equals(name)) return null;
                    if ("setLong".equals(name) && args.length >= 2) {
                        boundParam[(int) args[0] - 1] = args[1];
                        return null;
                    }
                    if ("setString".equals(name) && args.length >= 2) {
                        boundParam[(int) args[0] - 1] = args[1];
                        return null;
                    }
                    if ("executeQuery".equals(name)) {
                        if (sql.contains("FROM users WHERE email = ?")) {
                            String email = (String) boundParam[0];
                            List<Map<String, Object>> matched = new ArrayList<>();
                            for (Map<String, Object> u : users) {
                                if (email.equalsIgnoreCase((String) u.get("email"))) matched.add(u);
                            }
                            return createMockResultSet(matched);
                        }
                        if (sql.contains("FROM accounts WHERE user_id = ?")) {
                            Long uid = (Long) boundParam[0];
                            List<Map<String, Object>> matched = new ArrayList<>();
                            for (Map<String, Object> a : accounts) {
                                if (uid.equals(a.get("user_id"))) matched.add(a);
                            }
                            return createMockResultSet(matched);
                        }
                        if (sql.contains("FROM accounts WHERE account_number = ?")) {
                            String num = (String) boundParam[0];
                            List<Map<String, Object>> matched = new ArrayList<>();
                            for (Map<String, Object> a : accounts) {
                                if (num.equals(a.get("account_number"))) matched.add(a);
                            }
                            return createMockResultSet(matched);
                        }
                        return createMockResultSet(Collections.emptyList());
                    }
                    return null;
                }
        );
    }

    private static ResultSet createMockResultSet(List<Map<String, Object>> rows) {
        final int[] cursor = {-1};
        final boolean[] lastNull = {false};

        return (ResultSet) Proxy.newProxyInstance(
                MockControlledJdbcTest.class.getClassLoader(),
                new Class<?>[]{ResultSet.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("next".equals(name)) {
                        cursor[0]++;
                        return cursor[0] < rows.size();
                    }
                    if ("close".equals(name)) return null;
                    if ("wasNull".equals(name)) return lastNull[0];

                    if (cursor[0] < 0 || cursor[0] >= rows.size()) throw new SQLException("Cursor out of bounds");
                    Map<String, Object> r = rows.get(cursor[0]);
                    String col = (String) args[0];
                    Object val = r.get(col);
                    lastNull[0] = (val == null);

                    if ("getLong".equals(name)) return val != null ? ((Number) val).longValue() : 0L;
                    if ("getString".equals(name)) return val != null ? String.valueOf(val) : null;
                    if ("getInt".equals(name)) return val != null ? ((Number) val).intValue() : 0;
                    if ("getBigDecimal".equals(name)) return (BigDecimal) val;
                    if ("getBytes".equals(name)) return (byte[]) val;
                    if ("getTimestamp".equals(name)) return (Timestamp) val;
                    return null;
                }
        );
    }

    private static void runTest(String name, Runnable test) {
        try {
            test.run();
            System.out.println("  [PASS] " + name);
            testsPassed++;
        } catch (Throwable t) {
            System.err.println("  [FAIL] " + name + ": " + t.getMessage());
            testsFailed++;
        }
    }

    private static void assertTrue(boolean c, String m) { if (!c) throw new AssertionError(m); }
    private static void assertFalse(boolean c, String m) { if (c) throw new AssertionError(m); }
    private static void assertNull(Object o, String m) { if (o != null) throw new AssertionError(m); }
    private static void assertEquals(Object e, Object a, String m) {
        if (e == null && a == null) return;
        if (e != null && e.equals(a)) return;
        throw new AssertionError(m + " (Expected: " + e + ", Actual: " + a + ")");
    }
}

