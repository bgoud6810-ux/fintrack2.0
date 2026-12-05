package fintrack.dao.jdbc;

import fintrack.dao.AccountDao;
import fintrack.model.Account;
import fintrack.util.DatabaseConnection;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * JDBC implementation of AccountDao.
 * Aligned with MySQL fintrack_new.accounts schema:
 * - account_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - user_id BIGINT NOT NULL UNIQUE (Foreign key to users.user_id)
 * - account_number VARCHAR(32) NOT NULL UNIQUE
 * - balance DECIMAL(15,2) NOT NULL DEFAULT 0.00
 * - currency VARCHAR(8) NOT NULL DEFAULT 'INR'
 * - created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
 */
public class JdbcAccountDao implements AccountDao {

    private static final String SELECT_COLUMNS =
            "account_id, user_id, account_number, balance, currency, created_at";

    private final ConnectionSupplier connectionSupplier;

    public JdbcAccountDao() {
        this(DatabaseConnection::getConnection);
    }

    public JdbcAccountDao(ConnectionSupplier connectionSupplier) {
        this.connectionSupplier = connectionSupplier;
    }

    private Connection getConnection() throws SQLException {
        return connectionSupplier.getConnection();
    }

    @Override
    public Optional<Account> findByUserId(String userId) {
        long numericUserId = IdConverter.toLong(userId, "userId");
        String sql = "SELECT " + SELECT_COLUMNS + " FROM accounts WHERE user_id = ?";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, numericUserId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByUserId for user ID " + userId + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public Optional<Account> findByAccountId(String accountId) {
        long numericAccountId = IdConverter.toLong(accountId, "accountId");
        String sql = "SELECT " + SELECT_COLUMNS + " FROM accounts WHERE account_id = ?";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, numericAccountId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByAccountId for account ID " + accountId + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public Optional<Account> findByAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.trim().isEmpty()) {
            return Optional.empty();
        }
        String sql = "SELECT " + SELECT_COLUMNS + " FROM accounts WHERE account_number = ?";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, accountNumber.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByAccountNumber for: " + accountNumber + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public void save(Account account) {
        if (account == null) {
            throw new IllegalArgumentException("Account entity to save cannot be null.");
        }
        long numericUserId = IdConverter.toLong(account.getUserId(), "userId");

        String sql = "INSERT INTO accounts (user_id, account_number, balance, currency, created_at) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, numericUserId);
            ps.setString(2, account.getAccountNumber());
            ps.setBigDecimal(3, account.getBalance() != null ? account.getBalance() : BigDecimal.ZERO);
            ps.setString(4, account.getCurrency() != null ? account.getCurrency() : "INR");
            JdbcUtils.setNullableTimestamp(ps, 5, account.getCreatedAt() != null ? account.getCreatedAt() : LocalDateTime.now());

            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long genId = keys.getLong(1);
                    // Retain generated numeric ID for reference
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving account for user ID " + account.getUserId() + ": " + e.getMessage(), e);
        }
    }

    @Override
    public void update(Account account) {
        if (account == null) {
            throw new IllegalArgumentException("Account entity to update cannot be null.");
        }
        long numericAccountId = IdConverter.toLong(account.getAccountId(), "accountId");

        String sql = "UPDATE accounts SET balance = ?, currency = ? WHERE account_id = ?";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setBigDecimal(1, account.getBalance());
            ps.setString(2, account.getCurrency());
            ps.setLong(3, numericAccountId);

            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error updating account ID " + account.getAccountId() + ": " + e.getMessage(), e);
        }
    }

    private Account mapRow(ResultSet rs) throws SQLException {
        long accountId = rs.getLong("account_id");
        long userId = rs.getLong("user_id");
        String accountNumber = rs.getString("account_number");
        BigDecimal balance = rs.getBigDecimal("balance");
        String currency = rs.getString("currency");
        LocalDateTime createdAt = JdbcUtils.getNullableLocalDateTime(rs, "created_at");

        return new Account(
                IdConverter.toString(accountId),
                IdConverter.toString(userId),
                accountNumber,
                balance,
                currency,
                createdAt
        );
    }
}

