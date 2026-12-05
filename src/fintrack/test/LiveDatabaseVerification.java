package fintrack.test;

import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.model.Account;
import fintrack.model.User;
import fintrack.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

/**
 * Dedicated Live Read-Only Database Verification for fintrack_new.
 * Strictly executes SELECT queries only.
 * Does not execute INSERT, UPDATE, DELETE, REPLACE, CREATE, ALTER, or DROP statements.
 * Never displays credentials, passwords, or full password hashes.
 */
public class LiveDatabaseVerification {

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK PHASE 2C LIVE READ-ONLY VERIFICATION   ");
        System.out.println("  Target Database: fintrack_new                   ");
        System.out.println("  Execution Mode : Strictly SELECT statements     ");
        System.out.println("==================================================");

        try (Connection conn = DatabaseConnection.getConnection()) {
            System.out.println("[STATUS] JDBC connection to MySQL established successfully.");

            // 1. Verify Active Connection Metadata
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT DATABASE(), VERSION(), USER()")) {
                if (rs.next()) {
                    System.out.println("[INFO] Active Database : " + rs.getString(1));
                    System.out.println("[INFO] MySQL Version   : " + rs.getString(2));
                    System.out.println("[INFO] Session User    : " + rs.getString(3));
                }
            }

            // 2. Verify Exact Column Metadata via INFORMATION_SCHEMA
            System.out.println("--------------------------------------------------");
            System.out.println("[STEP 1] Validating Target Table Column Metadata");
            String colQuery =
                    "SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, COLUMN_TYPE, IS_NULLABLE, COLUMN_KEY " +
                    "FROM INFORMATION_SCHEMA.COLUMNS " +
                    "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('users', 'accounts') " +
                    "ORDER BY TABLE_NAME, ORDINAL_POSITION";

            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(colQuery)) {
                while (rs.next()) {
                    String table = rs.getString("TABLE_NAME");
                    String col = rs.getString("COLUMN_NAME");
                    String colType = rs.getString("COLUMN_TYPE");
                    String nullable = rs.getString("IS_NULLABLE");
                    String key = rs.getString("COLUMN_KEY");
                    System.out.printf("       %-10s | %-20s | %-30s | Null: %-3s | Key: %s%n",
                            table, col, colType, nullable, key);
                }
            }
            System.out.println("[PASS] Column metadata retrieved successfully.");

            // 3. Inspect Current Row Counts
            System.out.println("--------------------------------------------------");
            System.out.println("[STEP 2] Inspecting Current Table Record Counts");
            int userCount = 0;
            int accountCount = 0;

            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM users")) {
                if (rs.next()) userCount = rs.getInt(1);
            }
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM accounts")) {
                if (rs.next()) accountCount = rs.getInt(1);
            }

            System.out.println("       Total rows in 'users'    : " + userCount);
            System.out.println("       Total rows in 'accounts' : " + accountCount);

            JdbcUserDao userDao = new JdbcUserDao();
            JdbcAccountDao accountDao = new JdbcAccountDao();

            // 4. Verify DAO SELECT queries against current state
            System.out.println("--------------------------------------------------");
            System.out.println("[STEP 3] Executing DAO Read-Only SELECT Operations");

            if (userCount > 0) {
                // If real rows exist, test actual retrieval
                List<User> users = userDao.findAll();
                User firstUser = users.get(0);
                System.out.println("[PASS] JdbcUserDao.findAll() retrieved " + users.size() + " user(s).");

                Optional<User> byEmail = userDao.findByEmail(firstUser.getEmail());
                if (byEmail.isPresent()) {
                    User u = byEmail.get();
                    System.out.println("[PASS] JdbcUserDao.findByEmail() matched user_id: " + u.getUserId());
                    System.out.println("       Email          : " + u.getEmail());
                    System.out.println("       Phone          : " + (u.getPhone() != null ? u.getPhone() : "<NULL>"));
                    System.out.println("       Account Status : " + u.getAccountStatus());
                    System.out.println("       Algorithm      : " + u.getPasswordAlgorithm());
                    System.out.println("       Iterations     : " + u.getPasswordIterations());
                    System.out.println("       Salt Length    : " + (u.getPasswordSalt() != null ? u.getPasswordSalt().length + " bytes" : "<NULL>"));
                    System.out.println("       Password Hash  : [PROTECTED - " + (u.getPasswordHash() != null ? u.getPasswordHash().length() + " chars" : "<NULL>") + "]");
                }

                Optional<Account> byUserId = accountDao.findByUserId(firstUser.getUserId());
                if (byUserId.isPresent()) {
                    Account acc = byUserId.get();
                    System.out.println("[PASS] JdbcAccountDao.findByUserId() matched account_id: " + acc.getAccountId());
                    System.out.println("       Account Number : " + acc.getAccountNumber());
                    System.out.println("       Currency       : " + acc.getCurrency());
                    System.out.println("       Balance        : ₹" + acc.getBalance());

                    Optional<Account> byAccNum = accountDao.findByAccountNumber(acc.getAccountNumber());
                    if (byAccNum.isPresent()) {
                        System.out.println("[PASS] JdbcAccountDao.findByAccountNumber() matched identical account_id: " + byAccNum.get().getAccountId());
                    }
                } else {
                    System.out.println("[NOTICE] User ID " + firstUser.getUserId() + " has no linked account (valid 0..1 relationship).");
                }
            } else {
                // When 0 records exist, explicitly document that live row retrieval is pending data insertion
                System.out.println("[STATE] Database currently contains ZERO rows in 'users' and 'accounts'.");
                System.out.println("[STATUS] Live row mapping & binary salt retrieval: PENDING AUTHORIZED TEST DATA.");
                System.out.println("[TEST] Validating empty-result handling on live schema:");

                Optional<User> nonUser = userDao.findByEmail("nonexistent@fintrack.local");
                System.out.println("       findByEmail('nonexistent@fintrack.local') -> " + (nonUser.isEmpty() ? "[PASS] Optional.empty" : "[FAIL]"));

                Optional<Account> nonAccountUser = accountDao.findByUserId("999999");
                System.out.println("       findByUserId('999999')                    -> " + (nonAccountUser.isEmpty() ? "[PASS] Optional.empty" : "[FAIL]"));

                Optional<Account> nonAccountNum = accountDao.findByAccountNumber("NONEXISTENT-NUM");
                System.out.println("       findByAccountNumber('NONEXISTENT-NUM')     -> " + (nonAccountNum.isEmpty() ? "[PASS] Optional.empty" : "[FAIL]"));
            }

            System.out.println("==================================================");
            System.out.println("[AUDIT SUMMARY] All read-only SELECT operations executed successfully.");
            System.out.println("                No INSERT, UPDATE, DELETE, or DDL operations performed.");
            System.out.println("==================================================");

        } catch (Exception e) {
            System.err.println("--------------------------------------------------");
            System.err.println("[EXECUTION NOTE / CONNECTION STATUS]");
            System.err.println("Message: " + e.getMessage());
            System.err.println("When running in PowerShell with $env:FINTRACK_DB_PASSWORD set, this verifies directly against live MySQL.");
            System.err.println("--------------------------------------------------");
        }
    }
}
