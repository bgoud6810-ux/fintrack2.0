package fintrack.dao.jdbc;

import fintrack.dao.UserDao;
import fintrack.model.User;
import fintrack.util.DatabaseConnection;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of UserDao.
 * Aligned with MySQL fintrack_new.users schema:
 * - user_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - full_name VARCHAR(100)
 * - email VARCHAR(150) NOT NULL UNIQUE
 * - phone VARCHAR(15) NULL
 * - password_hash VARCHAR(128)/VARCHAR(255) NOT NULL
 * - password_salt VARBINARY(32) NOT NULL
 * - password_algorithm VARCHAR(50) NOT NULL
 * - password_iterations INT NOT NULL
 * - account_status ENUM('ACTIVE','BLOCKED','INACTIVE') NOT NULL
 * - password_changed_at DATETIME NULL
 * - created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
 */
public class JdbcUserDao implements UserDao {

    private static final String SELECT_COLUMNS =
            "user_id, full_name, email, phone, password_hash, password_salt, " +
            "password_algorithm, password_iterations, account_status, password_changed_at, created_at";

    private final ConnectionSupplier connectionSupplier;

    public JdbcUserDao() {
        this(DatabaseConnection::getConnection);
    }

    public JdbcUserDao(ConnectionSupplier connectionSupplier) {
        this.connectionSupplier = connectionSupplier;
    }

    private Connection getConnection() throws SQLException {
        return connectionSupplier.getConnection();
    }

    @Override
    public Optional<User> findById(String userId) {
        long numericId = IdConverter.toLong(userId, "userId");
        String sql = "SELECT " + SELECT_COLUMNS + " FROM users WHERE user_id = ?";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, numericId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findById for user ID: " + userId + " - " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public Optional<User> findByEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            return Optional.empty();
        }
        String sql = "SELECT " + SELECT_COLUMNS + " FROM users WHERE email = ?";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, email.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByEmail for: " + email + " - " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public Optional<User> findByPaymentId(String paymentId) {
        if (paymentId == null || paymentId.trim().isEmpty()) {
            return Optional.empty();
        }
        // In fintrack_new, users are uniquely identified by email (no payment_id column exists in users table)
        return findByEmail(paymentId.trim());
    }

    @Override
    public Optional<User> findByMobileNumber(String mobileNumber) {
        if (mobileNumber == null || mobileNumber.trim().isEmpty()) {
            return Optional.empty();
        }
        String sql = "SELECT " + SELECT_COLUMNS + " FROM users WHERE phone = ?";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, mobileNumber.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByMobileNumber for: " + mobileNumber + " - " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<User> findAll() {
        String sql = "SELECT " + SELECT_COLUMNS + " FROM users ORDER BY user_id ASC";
        List<User> list = new ArrayList<>();

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findAll users: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public void save(User user) {
        if (user == null) {
            throw new IllegalArgumentException("User entity to save cannot be null.");
        }

        String sql = "INSERT INTO users (full_name, email, phone, password_hash, password_salt, " +
                "password_algorithm, password_iterations, account_status, password_changed_at, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, user.getFullName());
            ps.setString(2, user.getEmail());
            JdbcUtils.setNullableString(ps, 3, user.getPhone());
            ps.setString(4, user.getPasswordHash());
            ps.setBytes(5, user.getPasswordSalt()); // Raw byte[] directly to VARBINARY(32)
            ps.setString(6, user.getPasswordAlgorithm());
            ps.setInt(7, user.getPasswordIterations());
            ps.setString(8, user.getAccountStatus() != null ? user.getAccountStatus() : "ACTIVE");
            JdbcUtils.setNullableTimestamp(ps, 9, user.getPasswordChangedAt());
            JdbcUtils.setNullableTimestamp(ps, 10, user.getCreatedAt() != null ? user.getCreatedAt() : LocalDateTime.now());

            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long genId = keys.getLong(1);
                    // Retain generated numeric ID for reference
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving user: " + user.getEmail() + " - " + e.getMessage(), e);
        }
    }

    @Override
    public void update(User user) {
        if (user == null) {
            throw new IllegalArgumentException("User entity to update cannot be null.");
        }
        long numericId = IdConverter.toLong(user.getUserId(), "userId");

        String sql = "UPDATE users SET full_name = ?, email = ?, phone = ?, password_hash = ?, password_salt = ?, " +
                "password_algorithm = ?, password_iterations = ?, account_status = ?, password_changed_at = ? " +
                "WHERE user_id = ?";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, user.getFullName());
            ps.setString(2, user.getEmail());
            JdbcUtils.setNullableString(ps, 3, user.getPhone());
            ps.setString(4, user.getPasswordHash());
            ps.setBytes(5, user.getPasswordSalt()); // Raw byte[] directly to VARBINARY(32)
            ps.setString(6, user.getPasswordAlgorithm());
            ps.setInt(7, user.getPasswordIterations());
            ps.setString(8, user.getAccountStatus() != null ? user.getAccountStatus() : "ACTIVE");
            JdbcUtils.setNullableTimestamp(ps, 9, user.getPasswordChangedAt());
            ps.setLong(10, numericId);

            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error updating user ID " + user.getUserId() + ": " + e.getMessage(), e);
        }
    }

    private User mapRow(ResultSet rs) throws SQLException {
        long userId = rs.getLong("user_id");
        String fullName = rs.getString("full_name");
        String email = rs.getString("email");
        String phone = rs.getString("phone");
        String passwordHash = rs.getString("password_hash");
        byte[] passwordSalt = rs.getBytes("password_salt"); // VARBINARY(32)
        String passwordAlgorithm = rs.getString("password_algorithm");
        int passwordIterations = rs.getInt("password_iterations");
        String accountStatus = rs.getString("account_status");
        LocalDateTime passwordChangedAt = JdbcUtils.getNullableLocalDateTime(rs, "password_changed_at");
        LocalDateTime createdAt = JdbcUtils.getNullableLocalDateTime(rs, "created_at");

        return new User(
                IdConverter.toString(userId),
                fullName,
                email,
                phone,
                email, // paymentId handle mapped to email
                passwordHash,
                passwordSalt,
                passwordAlgorithm,
                passwordIterations,
                accountStatus,
                passwordChangedAt,
                createdAt
        );
    }
}

