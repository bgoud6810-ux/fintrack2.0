package fintrack.dao.jdbc;

import fintrack.dao.SecurityEventDao;
import fintrack.model.SecurityEvent;
import fintrack.util.JsonValidator;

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
 * JDBC implementation of SecurityEventDao aligned with MySQL fintrack_new.security_events schema.
 * Enforces mandatory user_id, nullable session_id/transaction_id, ENUM verification_status,
 * and RFC 8259 JSON validation on event_details.
 */
public class JdbcSecurityEventDao implements SecurityEventDao {

    private final ConnectionSupplier connectionSupplier;

    public JdbcSecurityEventDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcSecurityEventDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validateSecurityEvent(SecurityEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("SecurityEvent cannot be null");
        }
        if (event.getActionType() == null || event.getActionType().trim().isEmpty()) {
            throw new IllegalArgumentException("action_type cannot be null or empty");
        }
        if (event.getActionType().length() > 100) {
            throw new IllegalArgumentException("action_type exceeds maximum length of 100 characters");
        }
        if (event.getVerificationStatus() == null || !SecurityEvent.isValidVerificationStatus(event.getVerificationStatus())) {
            throw new IllegalArgumentException("Invalid verification_status. Must be one of SUCCESS, FAILED, CANCELLED, LOCKED. Received: " + event.getVerificationStatus());
        }
        if (event.getReasonCode() != null && event.getReasonCode().length() > 100) {
            throw new IllegalArgumentException("reason_code exceeds maximum length of 100 characters");
        }
        if (event.getEventDetails() != null) {
            JsonValidator.validate(event.getEventDetails());
        }
    }

    @Override
    public void save(SecurityEvent event) {
        validateSecurityEvent(event);
        long userIdLong = IdConverter.toLong(event.getUserId(), "user_id");
        Long sessionIdLong = IdConverter.toNullableLong(event.getSessionId(), "session_id");
        Long transactionIdLong = IdConverter.toNullableLong(event.getTransactionId(), "transaction_id");

        String sql = "INSERT INTO security_events (user_id, session_id, transaction_id, action_type, verification_status, reason_code, event_details, event_time) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, userIdLong);
            JdbcUtils.setNullableLong(ps, 2, sessionIdLong);
            JdbcUtils.setNullableLong(ps, 3, transactionIdLong);
            ps.setString(4, event.getActionType());
            ps.setString(5, event.getVerificationStatus());
            JdbcUtils.setNullableString(ps, 6, event.getReasonCode());
            JdbcUtils.setNullableString(ps, 7, event.getEventDetails());
            LocalDateTime eventTime = event.getEventTime() != null ? event.getEventTime() : LocalDateTime.now();
            JdbcUtils.setNullableTimestamp(ps, 8, eventTime);

            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    long generatedId = rs.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error persisting SecurityEvent: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<SecurityEvent> findById(String eventId) {
        Long idLong = IdConverter.toNullableLong(eventId, "event_id");
        if (idLong == null) {
            return Optional.empty();
        }

        String sql = "SELECT event_id, user_id, session_id, transaction_id, action_type, verification_status, reason_code, event_details, event_time " +
                     "FROM security_events WHERE event_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, idLong);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapResultSetToSecurityEvent(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving SecurityEvent by ID: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<SecurityEvent> findByUserId(String userId) {
        Long userIdLong = IdConverter.toNullableLong(userId, "user_id");
        if (userIdLong == null) {
            return Collections.emptyList();
        }

        String sql = "SELECT event_id, user_id, session_id, transaction_id, action_type, verification_status, reason_code, event_details, event_time " +
                     "FROM security_events WHERE user_id = ? ORDER BY event_time DESC";

        List<SecurityEvent> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, userIdLong);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapResultSetToSecurityEvent(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving SecurityEvents by userId: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<SecurityEvent> findAll() {
        String sql = "SELECT event_id, user_id, session_id, transaction_id, action_type, verification_status, reason_code, event_details, event_time " +
                     "FROM security_events ORDER BY event_time DESC";

        List<SecurityEvent> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(mapResultSetToSecurityEvent(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving all SecurityEvents: " + e.getMessage(), e);
        }
        return list;
    }

    private SecurityEvent mapResultSetToSecurityEvent(ResultSet rs) throws SQLException {
        String eventId = IdConverter.toNullableString(rs.getLong("event_id"));
        String userId = IdConverter.toNullableString(rs.getLong("user_id"));
        long rawSessionId = rs.getLong("session_id");
        String sessionId = rs.wasNull() ? null : IdConverter.toNullableString(rawSessionId);
        long rawTransactionId = rs.getLong("transaction_id");
        String transactionId = rs.wasNull() ? null : IdConverter.toNullableString(rawTransactionId);
        String actionType = rs.getString("action_type");
        String verificationStatus = rs.getString("verification_status");
        String reasonCode = rs.getString("reason_code");
        String eventDetails = rs.getString("event_details");
        LocalDateTime eventTime = JdbcUtils.getNullableLocalDateTime(rs, "event_time");

        return new SecurityEvent(eventId, userId, sessionId, transactionId, actionType, verificationStatus, reasonCode, eventDetails, eventTime);
    }
}
