package fintrack.dao.jdbc;

import fintrack.dao.VerificationGrantDao;
import fintrack.model.VerificationGrant;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * JDBC implementation of VerificationGrantDao aligned with MySQL fintrack_new.verification_grants schema.
 * Enforces CHAR(64) token hashes, atomic single-row grant consumption using MySQL null-safe equality (<=>),
 * and ConnectionSupplier injection for transaction containment.
 */
public class JdbcVerificationGrantDao implements VerificationGrantDao {

    private final ConnectionSupplier connectionSupplier;

    public JdbcVerificationGrantDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcVerificationGrantDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validateTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.length() != 64 || !tokenHash.matches("^[0-9a-fA-F]{64}$")) {
            throw new IllegalArgumentException("grant_token_hash must be exactly 64 hexadecimal characters (SHA-256): " + tokenHash);
        }
    }

    @Override
    public void save(VerificationGrant grant) {
        if (grant == null) {
            throw new IllegalArgumentException("VerificationGrant cannot be null");
        }
        long sessionIdLong = IdConverter.toLong(grant.getSessionId(), "session_id");
        long userIdLong = IdConverter.toLong(grant.getUserId(), "user_id");
        validateTokenHash(grant.getGrantTokenHash());
        if (grant.getActionType() == null || grant.getActionType().trim().isEmpty()) {
            throw new IllegalArgumentException("action_type cannot be null or empty");
        }
        if (grant.getExpiresAt() == null) {
            throw new IllegalArgumentException("expires_at cannot be null");
        }

        Long recipientAccountIdLong = IdConverter.toNullableLong(grant.getRecipientAccountId(), "recipient_account_id");
        Long paymentRequestIdLong = IdConverter.toNullableLong(grant.getPaymentRequestId(), "payment_request_id");

        String sql = "INSERT INTO verification_grants (session_id, user_id, grant_token_hash, action_type, " +
                     "recipient_account_id, payment_request_id, amount, resource_reference, issued_at, expires_at, consumed_at) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, sessionIdLong);
            ps.setLong(2, userIdLong);
            ps.setString(3, grant.getGrantTokenHash());
            ps.setString(4, grant.getActionType());
            JdbcUtils.setNullableLong(ps, 5, recipientAccountIdLong);
            JdbcUtils.setNullableLong(ps, 6, paymentRequestIdLong);
            ps.setBigDecimal(7, grant.getAmount());
            JdbcUtils.setNullableString(ps, 8, grant.getResourceReference());
            LocalDateTime issuedAt = grant.getIssuedAt() != null ? grant.getIssuedAt() : LocalDateTime.now();
            JdbcUtils.setNullableTimestamp(ps, 9, issuedAt);
            ps.setTimestamp(10, Timestamp.valueOf(grant.getExpiresAt()));
            JdbcUtils.setNullableTimestamp(ps, 11, grant.getConsumedAt());

            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    long generatedId = rs.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error persisting VerificationGrant: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<VerificationGrant> findById(String grantId) {
        Long idLong = IdConverter.toNullableLong(grantId, "grant_id");
        if (idLong == null) {
            return Optional.empty();
        }

        String sql = "SELECT grant_id, session_id, user_id, grant_token_hash, action_type, recipient_account_id, " +
                     "payment_request_id, amount, resource_reference, issued_at, expires_at, consumed_at " +
                     "FROM verification_grants WHERE grant_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, idLong);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapResultSetToGrant(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving VerificationGrant by ID: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public Optional<VerificationGrant> findByTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.trim().isEmpty()) {
            return Optional.empty();
        }

        String sql = "SELECT grant_id, session_id, user_id, grant_token_hash, action_type, recipient_account_id, " +
                     "payment_request_id, amount, resource_reference, issued_at, expires_at, consumed_at " +
                     "FROM verification_grants WHERE grant_token_hash = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, tokenHash);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapResultSetToGrant(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving VerificationGrant by token hash: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public void markConsumed(String grantId) {
        Long idLong = IdConverter.toNullableLong(grantId, "grant_id");
        if (idLong == null) {
            return;
        }

        String sql = "UPDATE verification_grants SET consumed_at = CURRENT_TIMESTAMP WHERE grant_id = ? AND consumed_at IS NULL";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, idLong);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error marking VerificationGrant consumed: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean consumeGrant(String grantId, String userId, String sessionId, String actionType,
                                String recipientAccountId, String paymentRequestId,
                                BigDecimal amount, String resourceReference) {
        Long grantIdLong = IdConverter.toNullableLong(grantId, "grant_id");
        Long userIdLong = IdConverter.toNullableLong(userId, "user_id");
        Long sessionIdLong = IdConverter.toNullableLong(sessionId, "session_id");

        if (grantIdLong == null || userIdLong == null || sessionIdLong == null || actionType == null) {
            return false;
        }

        Long recipientAccountIdLong = IdConverter.toNullableLong(recipientAccountId, "recipient_account_id");
        Long paymentRequestIdLong = IdConverter.toNullableLong(paymentRequestId, "payment_request_id");

        // Atomic update validating all context with MySQL null-safe equality (<=>)
        String sql = "UPDATE verification_grants " +
                     "SET consumed_at = CURRENT_TIMESTAMP " +
                     "WHERE grant_id = ? " +
                     "  AND user_id = ? " +
                     "  AND session_id = ? " +
                     "  AND action_type = ? " +
                     "  AND recipient_account_id <=> ? " +
                     "  AND payment_request_id <=> ? " +
                     "  AND amount <=> ? " +
                     "  AND resource_reference <=> ? " +
                     "  AND consumed_at IS NULL " +
                     "  AND expires_at > CURRENT_TIMESTAMP";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, grantIdLong);
            ps.setLong(2, userIdLong);
            ps.setLong(3, sessionIdLong);
            ps.setString(4, actionType);
            JdbcUtils.setNullableLong(ps, 5, recipientAccountIdLong);
            JdbcUtils.setNullableLong(ps, 6, paymentRequestIdLong);
            ps.setBigDecimal(7, amount);
            JdbcUtils.setNullableString(ps, 8, resourceReference);

            int rowsAffected = ps.executeUpdate();
            return rowsAffected == 1;
        } catch (SQLException e) {
            throw new RuntimeException("Error atomically consuming VerificationGrant: " + e.getMessage(), e);
        }
    }

    private VerificationGrant mapResultSetToGrant(ResultSet rs) throws SQLException {
        String grantId = IdConverter.toNullableString(rs.getLong("grant_id"));
        String sessionId = IdConverter.toNullableString(rs.getLong("session_id"));
        String userId = IdConverter.toNullableString(rs.getLong("user_id"));
        String tokenHash = rs.getString("grant_token_hash");
        String actionType = rs.getString("action_type");
        String recipientAccountId = IdConverter.toNullableString(rs.getLong("recipient_account_id"));
        if (rs.wasNull()) recipientAccountId = null;
        String paymentRequestId = IdConverter.toNullableString(rs.getLong("payment_request_id"));
        if (rs.wasNull()) paymentRequestId = null;
        BigDecimal amount = rs.getBigDecimal("amount");
        String resourceReference = rs.getString("resource_reference");
        LocalDateTime issuedAt = JdbcUtils.getNullableLocalDateTime(rs, "issued_at");
        LocalDateTime expiresAt = JdbcUtils.getNullableLocalDateTime(rs, "expires_at");
        LocalDateTime consumedAt = JdbcUtils.getNullableLocalDateTime(rs, "consumed_at");

        return new VerificationGrant(grantId, sessionId, userId, tokenHash, actionType,
                recipientAccountId, paymentRequestId, amount, resourceReference, issuedAt, expiresAt, consumedAt);
    }
}
