package fintrack.dao.jdbc;

import fintrack.dao.SessionDao;
import fintrack.model.AuthSession;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of SessionDao aligned with MySQL fintrack_new.auth_sessions schema.
 * Enforces CHAR(64) SHA-256 session token hashes and supports ConnectionSupplier for transactional isolation.
 */
public class JdbcSessionDao implements SessionDao {

    private final ConnectionSupplier connectionSupplier;

    public JdbcSessionDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcSessionDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validateTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.length() != 64 || !tokenHash.matches("^[0-9a-fA-F]{64}$")) {
            throw new IllegalArgumentException("session_token_hash must be exactly 64 hexadecimal characters (SHA-256): " + tokenHash);
        }
    }

    @Override
    public void save(AuthSession session) {
        if (session == null) {
            throw new IllegalArgumentException("AuthSession cannot be null");
        }
        long userIdLong = IdConverter.toLong(session.getUserId(), "user_id");
        validateTokenHash(session.getSessionTokenHash());
        if (session.getExpiresAt() == null) {
            throw new IllegalArgumentException("expires_at cannot be null");
        }

        String sql = "INSERT INTO auth_sessions (user_id, session_token_hash, device_label, created_at, last_activity, expires_at, revoked_at) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, userIdLong);
            ps.setString(2, session.getSessionTokenHash());
            JdbcUtils.setNullableString(ps, 3, session.getDeviceLabel());
            LocalDateTime createdAt = session.getCreatedAt() != null ? session.getCreatedAt() : LocalDateTime.now();
            ps.setTimestamp(4, Timestamp.valueOf(createdAt));
            JdbcUtils.setNullableTimestamp(ps, 5, session.getLastActivity());
            ps.setTimestamp(6, Timestamp.valueOf(session.getExpiresAt()));
            JdbcUtils.setNullableTimestamp(ps, 7, session.getRevokedAt());

            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    long generatedId = rs.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error persisting AuthSession: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<AuthSession> findById(String sessionId) {
        Long idLong = IdConverter.toNullableLong(sessionId, "session_id");
        if (idLong == null) {
            return Optional.empty();
        }

        String sql = "SELECT session_id, user_id, session_token_hash, device_label, created_at, last_activity, expires_at, revoked_at " +
                     "FROM auth_sessions WHERE session_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, idLong);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapResultSetToSession(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving AuthSession by ID: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public Optional<AuthSession> findByTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.trim().isEmpty()) {
            return Optional.empty();
        }

        String sql = "SELECT session_id, user_id, session_token_hash, device_label, created_at, last_activity, expires_at, revoked_at " +
                     "FROM auth_sessions WHERE session_token_hash = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, tokenHash);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapResultSetToSession(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving AuthSession by token hash: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<AuthSession> findByUserId(String userId) {
        Long userIdLong = IdConverter.toNullableLong(userId, "user_id");
        if (userIdLong == null) {
            return Collections.emptyList();
        }

        String sql = "SELECT session_id, user_id, session_token_hash, device_label, created_at, last_activity, expires_at, revoked_at " +
                     "FROM auth_sessions WHERE user_id = ? ORDER BY created_at DESC";

        List<AuthSession> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userIdLong);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapResultSetToSession(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving AuthSessions by userId: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public void update(AuthSession session) {
        if (session == null) {
            throw new IllegalArgumentException("AuthSession cannot be null");
        }
        Long sessionIdLong = IdConverter.toNullableLong(session.getSessionId(), "session_id");
        if (sessionIdLong == null) {
            throw new IllegalArgumentException("Cannot update AuthSession without a valid sessionId");
        }

        String sql = "UPDATE auth_sessions SET device_label = ?, last_activity = ?, expires_at = ?, revoked_at = ? " +
                     "WHERE session_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            JdbcUtils.setNullableString(ps, 1, session.getDeviceLabel());
            JdbcUtils.setNullableTimestamp(ps, 2, session.getLastActivity());
            ps.setTimestamp(3, Timestamp.valueOf(session.getExpiresAt()));
            JdbcUtils.setNullableTimestamp(ps, 4, session.getRevokedAt());
            ps.setLong(5, sessionIdLong);

            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error updating AuthSession: " + e.getMessage(), e);
        }
    }

    @Override
    public void revoke(String sessionId) {
        Long sessionIdLong = IdConverter.toNullableLong(sessionId, "session_id");
        if (sessionIdLong == null) {
            return;
        }

        String sql = "UPDATE auth_sessions SET revoked_at = CURRENT_TIMESTAMP WHERE session_id = ? AND revoked_at IS NULL";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, sessionIdLong);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error revoking AuthSession: " + e.getMessage(), e);
        }
    }

    private AuthSession mapResultSetToSession(ResultSet rs) throws SQLException {
        String sessionId = IdConverter.toNullableString(rs.getLong("session_id"));
        String userId = IdConverter.toNullableString(rs.getLong("user_id"));
        String tokenHash = rs.getString("session_token_hash");
        String deviceLabel = rs.getString("device_label");
        LocalDateTime createdAt = JdbcUtils.getNullableLocalDateTime(rs, "created_at");
        LocalDateTime lastActivity = JdbcUtils.getNullableLocalDateTime(rs, "last_activity");
        LocalDateTime expiresAt = JdbcUtils.getNullableLocalDateTime(rs, "expires_at");
        LocalDateTime revokedAt = JdbcUtils.getNullableLocalDateTime(rs, "revoked_at");

        return new AuthSession(sessionId, userId, tokenHash, deviceLabel, createdAt, lastActivity, expiresAt, revokedAt);
    }
}
