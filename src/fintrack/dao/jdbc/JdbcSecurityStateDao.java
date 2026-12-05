package fintrack.dao.jdbc;

import fintrack.dao.SecurityStateDao;
import fintrack.model.SecurityState;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * JDBC implementation of SecurityStateDao aligned with MySQL fintrack_new.security_state schema.
 * Enforces concurrency-safe atomic failed attempts, deterministic 3-attempt 5-minute lockout,
 * last_successful_auth tracking, and ConnectionSupplier injection for transaction containment.
 */
public class JdbcSecurityStateDao implements SecurityStateDao {

    private final ConnectionSupplier connectionSupplier;

    public JdbcSecurityStateDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcSecurityStateDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    @Override
    public Optional<SecurityState> findByUserId(String userId) {
        Long userIdLong = IdConverter.toNullableLong(userId, "user_id");
        if (userIdLong == null) {
            return Optional.empty();
        }

        String sql = "SELECT user_id, failed_attempts, locked_until, last_failed_attempt, last_successful_auth, updated_at " +
                     "FROM security_state WHERE user_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userIdLong);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapResultSetToSecurityState(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving SecurityState by userId: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public void recordFailedAttempt(String userId) {
        long userIdLong = IdConverter.toLong(userId, "user_id");

        // Atomic, concurrency-safe upsert: increments failed_attempts and locks account for 5 minutes if >= 3
        String sql = "INSERT INTO security_state (user_id, failed_attempts, locked_until, last_failed_attempt, last_successful_auth) " +
                     "VALUES (?, 1, NULL, CURRENT_TIMESTAMP, NULL) " +
                     "ON DUPLICATE KEY UPDATE " +
                     "    locked_until = IF(failed_attempts >= 2, DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 5 MINUTE), locked_until), " +
                     "    failed_attempts = failed_attempts + 1, " +
                     "    last_failed_attempt = CURRENT_TIMESTAMP";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userIdLong);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error recording failed attempt in SecurityState: " + e.getMessage(), e);
        }
    }

    @Override
    public void resetFailedAttempts(String userId) {
        long userIdLong = IdConverter.toLong(userId, "user_id");

        // Atomic, concurrency-safe auth success: resets failed_attempts to 0, clears lockout, updates last_successful_auth
        String sql = "INSERT INTO security_state (user_id, failed_attempts, locked_until, last_failed_attempt, last_successful_auth) " +
                     "VALUES (?, 0, NULL, NULL, CURRENT_TIMESTAMP) " +
                     "ON DUPLICATE KEY UPDATE " +
                     "    failed_attempts = 0, " +
                     "    locked_until = NULL, " +
                     "    last_successful_auth = CURRENT_TIMESTAMP";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userIdLong);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error resetting failed attempts in SecurityState: " + e.getMessage(), e);
        }
    }

    @Override
    public void unlockUser(String userId) {
        Long userIdLong = IdConverter.toNullableLong(userId, "user_id");
        if (userIdLong == null) {
            return;
        }

        String sql = "UPDATE security_state SET failed_attempts = 0, locked_until = NULL WHERE user_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userIdLong);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error unlocking user in SecurityState: " + e.getMessage(), e);
        }
    }

    @Override
    public void update(SecurityState state) {
        if (state == null) {
            throw new IllegalArgumentException("SecurityState cannot be null");
        }
        long userIdLong = IdConverter.toLong(state.getUserId(), "user_id");

        String sql = "INSERT INTO security_state (user_id, failed_attempts, locked_until, last_failed_attempt, last_successful_auth) " +
                     "VALUES (?, ?, ?, ?, ?) " +
                     "ON DUPLICATE KEY UPDATE " +
                     "    failed_attempts = VALUES(failed_attempts), " +
                     "    locked_until = VALUES(locked_until), " +
                     "    last_failed_attempt = VALUES(last_failed_attempt), " +
                     "    last_successful_auth = VALUES(last_successful_auth)";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userIdLong);
            ps.setInt(2, state.getFailedAttempts());
            JdbcUtils.setNullableTimestamp(ps, 3, state.getLockedUntil());
            JdbcUtils.setNullableTimestamp(ps, 4, state.getLastFailedAttempt());
            JdbcUtils.setNullableTimestamp(ps, 5, state.getLastSuccessfulAuth());

            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error updating SecurityState: " + e.getMessage(), e);
        }
    }

    private SecurityState mapResultSetToSecurityState(ResultSet rs) throws SQLException {
        String userId = IdConverter.toNullableString(rs.getLong("user_id"));
        int failedAttempts = rs.getInt("failed_attempts");
        LocalDateTime lockedUntil = JdbcUtils.getNullableLocalDateTime(rs, "locked_until");
        LocalDateTime lastFailedAttempt = JdbcUtils.getNullableLocalDateTime(rs, "last_failed_attempt");
        LocalDateTime lastSuccessfulAuth = JdbcUtils.getNullableLocalDateTime(rs, "last_successful_auth");
        LocalDateTime updatedAt = JdbcUtils.getNullableLocalDateTime(rs, "updated_at");

        return new SecurityState(userId, failedAttempts, lockedUntil, lastFailedAttempt, lastSuccessfulAuth, updatedAt);
    }
}
