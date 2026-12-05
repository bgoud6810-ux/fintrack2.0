package fintrack.dao.jdbc;

import fintrack.dao.TransactionDao;
import fintrack.model.Transaction;
import fintrack.model.TransactionCategory;
import fintrack.model.TransactionType;
import fintrack.util.TransactionCategoryClassifier;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of TransactionDao aligned with MySQL
 * fintrack_new.transactions schema:
 * - transaction_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - sender_account_id BIGINT NULL (FK to accounts.account_id)
 * - receiver_account_id BIGINT NULL (FK to accounts.account_id)
 * - transaction_type
 * ENUM('EXPENSE','TRANSFER','RECEIVED','DEPOSIT','WITHDRAWAL','PAYMENT_REQUEST')
 * NOT NULL
 * - amount DECIMAL(15,2) NOT NULL
 * - status ENUM('SUCCESS','PENDING','FAILED','CANCELLED') NOT NULL DEFAULT
 * 'SUCCESS'
 * - idempotency_key VARCHAR(100) NOT NULL UNIQUE
 * - description TEXT NULL
 * - created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
 * - completed_at TIMESTAMP NULL
 *
 * Uses LEFT JOIN with accounts and users so deposits (sender_account_id IS
 * NULL)
 * and withdrawals (receiver_account_id IS NULL) are never excluded.
 */
public class JdbcTransactionDao implements TransactionDao {

    private static final String SELECT_BASE = "SELECT t.transaction_id, t.sender_account_id, t.receiver_account_id, " +
            "       t.transaction_type, t.amount, t.status, t.idempotency_key, " +
            "       t.description, t.created_at, t.completed_at, " +
            "       sa.user_id AS sender_user_id, su.full_name AS sender_name, " +
            "       ra.user_id AS receiver_user_id, ru.full_name AS receiver_name " +
            "FROM transactions t " +
            "LEFT JOIN accounts sa ON t.sender_account_id = sa.account_id " +
            "LEFT JOIN users su ON sa.user_id = su.user_id " +
            "LEFT JOIN accounts ra ON t.receiver_account_id = ra.account_id " +
            "LEFT JOIN users ru ON ra.user_id = ru.user_id ";

    private final ConnectionSupplier connectionSupplier;

    public JdbcTransactionDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcTransactionDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validateTransaction(Transaction transaction) {
        if (transaction == null) {
            throw new IllegalArgumentException("Transaction cannot be null.");
        }
        if (transaction.getAmount() == null || transaction.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Transaction amount must be positive.");
        }
        if (transaction.getIdempotencyKey() == null || transaction.getIdempotencyKey().trim().isEmpty()) {
            throw new IllegalArgumentException("Transaction idempotency_key cannot be null or empty.");
        }
        if (transaction.getType() == null) {
            throw new IllegalArgumentException("Transaction type cannot be null.");
        }

        Long senderAccountId = IdConverter.toNullableLong(transaction.getSenderAccountId(), "sender_account_id");
        Long receiverAccountId = IdConverter.toNullableLong(transaction.getReceiverAccountId(), "receiver_account_id");

        if (senderAccountId == null && receiverAccountId == null) {
            throw new IllegalArgumentException(
                    "At least one of sender_account_id or receiver_account_id must be provided.");
        }
    }

    private static String toDbTransactionType(TransactionType type) {
        if (type == null) {
            return "TRANSFER";
        }
        switch (type) {
            case DEPOSIT:
                return "DEPOSIT";
            case WITHDRAWAL:
                return "WITHDRAWAL";
            case EXPENSE:
                return "EXPENSE";
            case RECEIVED:
                return "RECEIVED";
            case TRANSFER:
            default:
                return "TRANSFER";
        }
    }

    private static TransactionType fromDbTransactionType(String dbType) {
        if (dbType == null) {
            return TransactionType.TRANSFER;
        }
        String upper = dbType.trim().toUpperCase();
        switch (upper) {
            case "DEPOSIT":
                return TransactionType.DEPOSIT;
            case "WITHDRAWAL":
                return TransactionType.WITHDRAWAL;
            case "EXPENSE":
                return TransactionType.EXPENSE;
            case "RECEIVED":
                return TransactionType.RECEIVED;
            case "PAYMENT_REQUEST":
            case "TRANSFER":
            default:
                return TransactionType.TRANSFER;
        }
    }

    private static TransactionCategory mapCategory(TransactionType type) {
        if (type == null) {
            return TransactionCategory.OTHER;
        }
        switch (type) {
            case DEPOSIT:
                return TransactionCategory.DEPOSIT;
            case WITHDRAWAL:
                return TransactionCategory.WITHDRAWAL;
            case TRANSFER:
            case RECEIVED:
                return TransactionCategory.TRANSFER;
            case EXPENSE:
            default:
                return TransactionCategory.OTHER;
        }
    }

    private static String validateStatus(String status) {
        if (status == null || status.trim().isEmpty()) {
            return "SUCCESS";
        }
        String upper = status.trim().toUpperCase();
        switch (upper) {
            case "SUCCESS":
            case "PENDING":
            case "FAILED":
            case "CANCELLED":
                return upper;
            default:
                throw new IllegalArgumentException("Invalid transaction status: '" + status +
                        "'. Must be one of SUCCESS, PENDING, FAILED, CANCELLED.");
        }
    }

    @Override
    public void save(Transaction transaction) {
        validateTransaction(transaction);

        Long senderAccountId = IdConverter.toNullableLong(transaction.getSenderAccountId(), "sender_account_id");
        Long receiverAccountId = IdConverter.toNullableLong(transaction.getReceiverAccountId(), "receiver_account_id");
        String dbType = toDbTransactionType(transaction.getType());
        String status = validateStatus(transaction.getStatus());
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime createdAt = transaction.getTimestamp() != null ? transaction.getTimestamp() : now;
        LocalDateTime completedAt = "SUCCESS".equalsIgnoreCase(status) ? createdAt : null;

        String sql = "INSERT INTO transactions (sender_account_id, receiver_account_id, transaction_type, " +
                "amount, status, idempotency_key, description, created_at, completed_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            JdbcUtils.setNullableLong(ps, 1, senderAccountId);
            JdbcUtils.setNullableLong(ps, 2, receiverAccountId);
            ps.setString(3, dbType);
            ps.setBigDecimal(4, transaction.getAmount());
            ps.setString(5, status);
            ps.setString(6, transaction.getIdempotencyKey());
            JdbcUtils.setNullableString(ps, 7, transaction.getDescription());
            JdbcUtils.setNullableTimestamp(ps, 8, createdAt);
            JdbcUtils.setNullableTimestamp(ps, 9, completedAt);

            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long genId = keys.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving transaction (idempotency_key: " +
                    transaction.getIdempotencyKey() + "): " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<Transaction> findById(String transactionId) {
        Long id = IdConverter.toNullableLong(transactionId, "transaction_id");
        if (id == null) {
            return Optional.empty();
        }

        String sql = SELECT_BASE + "WHERE t.transaction_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(
                    "Error executing findById for transaction ID " + transactionId + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public Optional<Transaction> findByReferenceNumber(String referenceNumber) {
        if (referenceNumber == null || referenceNumber.trim().isEmpty()) {
            return Optional.empty();
        }
        String trimmed = referenceNumber.trim();
        if (!trimmed.toUpperCase().startsWith("FTX-")) {
            return Optional.empty();
        }
        String numericPart = trimmed.substring(4);
        try {
            long txId = Long.parseLong(numericPart);
            return findById(String.valueOf(txId));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<Transaction> findByIdempotencyKey(String key) {
        if (key == null || key.trim().isEmpty()) {
            return Optional.empty();
        }

        String sql = SELECT_BASE + "WHERE t.idempotency_key = ?";

        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, key.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByIdempotencyKey for: " + key + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<Transaction> findByUserId(String userId) {
        long uid = IdConverter.toLong(userId, "user_id");
        String sql = SELECT_BASE +
                "WHERE sa.user_id = ? OR ra.user_id = ? " +
                "ORDER BY t.created_at DESC, t.transaction_id DESC";

        List<Transaction> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, uid);
            ps.setLong(2, uid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByUserId for user ID " + userId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<Transaction> findByAccountId(String accountId) {
        long aid = IdConverter.toLong(accountId, "account_id");
        String sql = SELECT_BASE +
                "WHERE t.sender_account_id = ? OR t.receiver_account_id = ? " +
                "ORDER BY t.created_at DESC, t.transaction_id DESC";

        List<Transaction> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, aid);
            ps.setLong(2, aid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(
                    "Error executing findByAccountId for account ID " + accountId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<Transaction> findBySenderAccountId(String senderAccountId) {
        Long aid = IdConverter.toNullableLong(senderAccountId, "sender_account_id");
        if (aid == null) {
            return Collections.emptyList();
        }

        String sql = SELECT_BASE +
                "WHERE t.sender_account_id = ? " +
                "ORDER BY t.created_at DESC, t.transaction_id DESC";

        List<Transaction> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, aid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(
                    "Error executing findBySenderAccountId for: " + senderAccountId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<Transaction> findByReceiverAccountId(String receiverAccountId) {
        Long aid = IdConverter.toNullableLong(receiverAccountId, "receiver_account_id");
        if (aid == null) {
            return Collections.emptyList();
        }

        String sql = SELECT_BASE +
                "WHERE t.receiver_account_id = ? " +
                "ORDER BY t.created_at DESC, t.transaction_id DESC";

        List<Transaction> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, aid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(
                    "Error executing findByReceiverAccountId for: " + receiverAccountId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<Transaction> findAll() {
        String sql = SELECT_BASE + "ORDER BY t.created_at DESC, t.transaction_id DESC";

        List<Transaction> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findAll transactions: " + e.getMessage(), e);
        }
        return list;
    }

    private Transaction mapRow(ResultSet rs) throws SQLException {
        long txId = rs.getLong("transaction_id");
        Long senderAccountIdLong = JdbcUtils.getNullableLong(rs, "sender_account_id");
        Long receiverAccountIdLong = JdbcUtils.getNullableLong(rs, "receiver_account_id");
        String txTypeStr = rs.getString("transaction_type");
        BigDecimal amount = rs.getBigDecimal("amount");
        String status = rs.getString("status");
        String idempotencyKey = rs.getString("idempotency_key");
        String description = rs.getString("description");
        LocalDateTime createdAt = JdbcUtils.getNullableLocalDateTime(rs, "created_at");

        // Joined fields
        Long senderUserIdLong = JdbcUtils.getNullableLong(rs, "sender_user_id");
        String senderName = rs.getString("sender_name");
        Long receiverUserIdLong = JdbcUtils.getNullableLong(rs, "receiver_user_id");
        String receiverName = rs.getString("receiver_name");

        String senderAccountId = IdConverter.toNullableString(senderAccountIdLong);
        String receiverAccountId = IdConverter.toNullableString(receiverAccountIdLong);
        String senderUserId = IdConverter.toNullableString(senderUserIdLong);
        String receiverUserId = IdConverter.toNullableString(receiverUserIdLong);

        String refNumber = String.format("FTX-%08d", txId);
        TransactionType type = fromDbTransactionType(txTypeStr);
        TransactionCategory category = TransactionCategoryClassifier.classify(type, description);

        String resolvedSenderName = senderName != null ? senderName
                : (senderAccountId != null ? "Account #" + senderAccountId : "Deposit");
        String resolvedReceiverName = receiverName != null ? receiverName
                : (receiverAccountId != null ? "Account #" + receiverAccountId : "Cash Withdrawal");

        return new Transaction(
                IdConverter.toString(txId),
                senderAccountId,
                receiverAccountId,
                amount,
                type,
                description,
                status != null ? status : "SUCCESS",
                idempotencyKey,
                createdAt != null ? createdAt : LocalDateTime.now(),
                refNumber,
                senderUserId,
                receiverUserId,
                resolvedSenderName,
                resolvedReceiverName,
                category);
    }
}
