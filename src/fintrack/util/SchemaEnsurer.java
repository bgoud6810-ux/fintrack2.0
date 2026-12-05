package fintrack.util;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Non-destructive, idempotent MySQL schema alignment helper for {@code fintrack_new}.
 *
 * <p>Resolves runtime errors seen when an existing Phase 1/2 database is missing the
 * newer tables ({@code contacts}, {@code chat_messages}, {@code budgets},
 * {@code spending_alerts}) or still uses a pre-P1 {@code transactions.transaction_type}
 * ENUM lacking {@code EXPENSE} / {@code RECEIVED}.</p>
 *
 * <p>Never drops, truncates, or deletes existing data.</p>
 */
public final class SchemaEnsurer {

    private static volatile boolean ensuredOnce = false;

    private SchemaEnsurer() {
    }

    /**
     * Runs {@link #ensureSchema()} at most once per JVM when database credentials are configured.
     */
    public static void ensureIfConfigured() {
        if (ensuredOnce || !DatabaseConnection.isConfigured()) {
            return;
        }
        synchronized (SchemaEnsurer.class) {
            if (ensuredOnce || !DatabaseConnection.isConfigured()) {
                return;
            }
            try {
                ensureSchema();
                ensuredOnce = true;
            } catch (Exception e) {
                DbErrorInfo.log("schema alignment", e);
            }
        }
    }

    /**
     * Resets the per-JVM flag (intended for tests or re-checks).
     */
    public static synchronized void resetCache() {
        ensuredOnce = false;
    }

    /**
     * Ensures missing Phase 2/web tables exist and {@code transactions.transaction_type}
     * accepts all domain values ({@code EXPENSE}, {@code TRANSFER}, {@code RECEIVED},
     * {@code DEPOSIT}, {@code WITHDRAWAL}, {@code PAYMENT_REQUEST}).
     */
    public static void ensureSchema() throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            widenTransactionTypeEnumIfNeeded(conn);
            executeDdl(conn, CREATE_CONTACTS_SQL);
            executeDdl(conn, CREATE_CHAT_MESSAGES_SQL);
            executeDdl(conn, CREATE_BUDGETS_SQL);
            executeDdl(conn, CREATE_SPENDING_ALERTS_SQL);
        }
    }

    private static void widenTransactionTypeEnumIfNeeded(Connection conn) throws SQLException {
        String checkSql = "SELECT COLUMN_TYPE FROM INFORMATION_SCHEMA.COLUMNS " +
                          "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'transactions' " +
                          "AND COLUMN_NAME = 'transaction_type' LIMIT 1";
        String columnType = null;
        try (PreparedStatement ps = conn.prepareStatement(checkSql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                columnType = rs.getString("COLUMN_TYPE");
            }
        }
        if (columnType != null && (!columnType.contains("'EXPENSE'") || !columnType.contains("'RECEIVED'"))) {
            executeDdl(conn,
                    "ALTER TABLE transactions MODIFY COLUMN transaction_type " +
                    "ENUM('EXPENSE','TRANSFER','RECEIVED','DEPOSIT','WITHDRAWAL','PAYMENT_REQUEST') NOT NULL");
        }
    }

    private static void executeDdl(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        }
    }

    private static final String CREATE_CONTACTS_SQL =
            "CREATE TABLE IF NOT EXISTS contacts (" +
            "contact_id BIGINT NOT NULL AUTO_INCREMENT, " +
            "owner_user_id BIGINT NOT NULL, " +
            "contact_user_id BIGINT NOT NULL, " +
            "name VARCHAR(120) NOT NULL, " +
            "mobile_number VARCHAR(15) NOT NULL, " +
            "payment_id VARCHAR(64) NOT NULL, " +
            "avatar_color VARCHAR(16) NOT NULL DEFAULT '#6C5CE7', " +
            "PRIMARY KEY (contact_id), " +
            "UNIQUE KEY uq_contacts_owner_contact (owner_user_id, contact_user_id), " +
            "KEY idx_contacts_owner_user_id (owner_user_id), " +
            "KEY idx_contacts_contact_user_id (contact_user_id), " +
            "CONSTRAINT fk_contacts_owner FOREIGN KEY (owner_user_id) REFERENCES users (user_id) ON DELETE CASCADE, " +
            "CONSTRAINT fk_contacts_contact_user FOREIGN KEY (contact_user_id) REFERENCES users (user_id) ON DELETE CASCADE, " +
            "CONSTRAINT chk_contacts_distinct_users CHECK (owner_user_id <> contact_user_id)" +
            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci";

    private static final String CREATE_CHAT_MESSAGES_SQL =
            "CREATE TABLE IF NOT EXISTS chat_messages (" +
            "message_id BIGINT NOT NULL AUTO_INCREMENT, " +
            "sender_user_id BIGINT NOT NULL, " +
            "receiver_user_id BIGINT NOT NULL, " +
            "message_text TEXT NOT NULL, " +
            "is_payment_request BOOLEAN NOT NULL DEFAULT FALSE, " +
            "request_amount DECIMAL(15,2) NULL DEFAULT NULL, " +
            "request_status ENUM('PENDING','PAID','CANCELLED') NULL DEFAULT NULL, " +
            "reference_number VARCHAR(64) NULL DEFAULT NULL, " +
            "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, " +
            "PRIMARY KEY (message_id), " +
            "KEY idx_chat_messages_participants (sender_user_id, receiver_user_id), " +
            "KEY idx_chat_messages_created_at (created_at), " +
            "KEY idx_chat_messages_request_status (request_status), " +
            "CONSTRAINT fk_chat_messages_sender FOREIGN KEY (sender_user_id) REFERENCES users (user_id) ON DELETE CASCADE, " +
            "CONSTRAINT fk_chat_messages_receiver FOREIGN KEY (receiver_user_id) REFERENCES users (user_id) ON DELETE CASCADE, " +
            "CONSTRAINT chk_chat_messages_distinct_users CHECK (sender_user_id <> receiver_user_id), " +
            "CONSTRAINT chk_chat_messages_request_amount_positive CHECK (request_amount IS NULL OR request_amount > 0)" +
            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci";

    private static final String CREATE_BUDGETS_SQL =
            "CREATE TABLE IF NOT EXISTS budgets (" +
            "budget_id BIGINT NOT NULL AUTO_INCREMENT, " +
            "user_id BIGINT NOT NULL, " +
            "category ENUM('FOOD','TRANSPORT','SHOPPING','BILLS','EDUCATION','ENTERTAINMENT','PERSONAL','OTHER','TRANSFER','DEPOSIT','WITHDRAWAL') NOT NULL, " +
            "allocated_amount DECIMAL(15,2) NOT NULL, " +
            "period CHAR(7) NOT NULL, " +
            "PRIMARY KEY (budget_id), " +
            "UNIQUE KEY uq_budgets_user_category_period (user_id, category, period), " +
            "KEY idx_budgets_user_period (user_id, period), " +
            "CONSTRAINT fk_budgets_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE, " +
            "CONSTRAINT chk_budgets_amount_nonnegative CHECK (allocated_amount >= 0), " +
            "CONSTRAINT chk_budgets_period_format CHECK (CHAR_LENGTH(period) = 7 AND SUBSTRING(period, 5, 1) = '-')" +
            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci";

    private static final String CREATE_SPENDING_ALERTS_SQL =
            "CREATE TABLE IF NOT EXISTS spending_alerts (" +
            "alert_id BIGINT NOT NULL AUTO_INCREMENT, " +
            "user_id BIGINT NOT NULL, " +
            "limit_type ENUM('DAILY','WEEKLY','MONTHLY') NOT NULL, " +
            "threshold_percent INT NOT NULL, " +
            "current_spent DECIMAL(15,2) NOT NULL, " +
            "limit_amount DECIMAL(15,2) NOT NULL, " +
            "alert_message VARCHAR(255) NOT NULL, " +
            "period_identifier VARCHAR(32) NOT NULL, " +
            "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, " +
            "PRIMARY KEY (alert_id), " +
            "KEY idx_spending_alerts_user_id (user_id), " +
            "KEY idx_spending_alerts_lookup (user_id, limit_type, threshold_percent, period_identifier), " +
            "CONSTRAINT fk_spending_alerts_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE, " +
            "CONSTRAINT chk_spending_alerts_threshold CHECK (threshold_percent IN (50, 80, 100, 101)), " +
            "CONSTRAINT chk_spending_alerts_current_spent_nonnegative CHECK (current_spent >= 0), " +
            "CONSTRAINT chk_spending_alerts_limit_positive CHECK (limit_amount > 0)" +
            ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci";
}
