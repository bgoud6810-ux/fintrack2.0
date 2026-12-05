package fintrack.dao.jdbc;

import fintrack.dao.ChatDao;
import fintrack.model.ChatMessage;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of ChatDao aligned with MySQL fintrack_new.chat_messages schema:
 * - message_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - sender_user_id BIGINT NOT NULL (FK to users.user_id)
 * - receiver_user_id BIGINT NOT NULL (FK to users.user_id)
 * - message_text TEXT NOT NULL
 * - is_payment_request BOOLEAN NOT NULL DEFAULT FALSE
 * - request_amount DECIMAL(15,2) NULL
 * - request_status ENUM('PENDING','PAID','CANCELLED') NULL
 * - reference_number VARCHAR(64) NULL
 * - created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
 */
public class JdbcChatDao implements ChatDao {

    private static final String SELECT_COLUMNS =
            "message_id, sender_user_id, receiver_user_id, message_text, is_payment_request, " +
            "request_amount, request_status, reference_number, created_at";

    private final ConnectionSupplier connectionSupplier;

    public JdbcChatDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcChatDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validateMessage(ChatMessage msg) {
        if (msg == null) {
            throw new IllegalArgumentException("ChatMessage cannot be null.");
        }
        long senderId = IdConverter.toLong(msg.getSenderUserId(), "sender_user_id");
        long receiverId = IdConverter.toLong(msg.getReceiverUserId(), "receiver_user_id");
        if (senderId == receiverId) {
            throw new IllegalArgumentException("Sender and receiver cannot be the same user.");
        }
        if (msg.getText() == null || msg.getText().trim().isEmpty()) {
            throw new IllegalArgumentException("Message text cannot be null or empty.");
        }
        if (msg.isPaymentRequest()) {
            if (msg.getRequestAmount() == null || msg.getRequestAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Payment request amount must be positive.");
            }
            validateRequestStatus(msg.getRequestStatus());
        }
    }

    private static String validateRequestStatus(String status) {
        if (status == null || status.trim().isEmpty()) {
            return "PENDING";
        }
        String upper = status.trim().toUpperCase();
        switch (upper) {
            case "PENDING":
            case "PAID":
            case "CANCELLED":
                return upper;
            default:
                throw new IllegalArgumentException("Invalid chat request_status: '" + status +
                        "'. Must be one of PENDING, PAID, CANCELLED.");
        }
    }

    @Override
    public void save(ChatMessage message) {
        validateMessage(message);
        long senderId = IdConverter.toLong(message.getSenderUserId(), "sender_user_id");
        long receiverId = IdConverter.toLong(message.getReceiverUserId(), "receiver_user_id");
        LocalDateTime createdAt = message.getTimestamp() != null ? message.getTimestamp() : LocalDateTime.now();

        String sql = "INSERT INTO chat_messages (sender_user_id, receiver_user_id, message_text, " +
                     "is_payment_request, request_amount, request_status, reference_number, created_at) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, senderId);
            ps.setLong(2, receiverId);
            ps.setString(3, message.getText().trim());
            ps.setBoolean(4, message.isPaymentRequest());
            if (message.isPaymentRequest() && message.getRequestAmount() != null) {
                ps.setBigDecimal(5, message.getRequestAmount());
                ps.setString(6, validateRequestStatus(message.getRequestStatus()));
            } else {
                ps.setNull(5, Types.DECIMAL);
                ps.setNull(6, Types.VARCHAR);
            }
            JdbcUtils.setNullableString(ps, 7, message.getReferenceNumber());
            JdbcUtils.setNullableTimestamp(ps, 8, createdAt);

            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    keys.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving chat message: " + e.getMessage(), e);
        }
    }

    @Override
    public List<ChatMessage> findConversation(String userA, String userB) {
        Long idA = IdConverter.toNullableLong(userA, "userA");
        Long idB = IdConverter.toNullableLong(userB, "userB");
        if (idA == null || idB == null) {
            return Collections.emptyList();
        }

        String sql = "SELECT " + SELECT_COLUMNS + " FROM chat_messages " +
                     "WHERE (sender_user_id = ? AND receiver_user_id = ?) " +
                     "   OR (sender_user_id = ? AND receiver_user_id = ?) " +
                     "ORDER BY created_at ASC, message_id ASC";

        List<ChatMessage> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, idA);
            ps.setLong(2, idB);
            ps.setLong(3, idB);
            ps.setLong(4, idA);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving conversation: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public Optional<ChatMessage> findById(String messageId) {
        Long id = IdConverter.toNullableLong(messageId, "message_id");
        if (id == null) {
            return Optional.empty();
        }

        String sql = "SELECT " + SELECT_COLUMNS + " FROM chat_messages WHERE message_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findById for message ID " + messageId + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public void update(ChatMessage message) {
        if (message == null) {
            throw new IllegalArgumentException("ChatMessage cannot be null.");
        }
        long id = IdConverter.toLong(message.getMessageId(), "message_id");
        String status = message.isPaymentRequest() ? validateRequestStatus(message.getRequestStatus()) : null;

        String sql = "UPDATE chat_messages SET request_status = ?, reference_number = ? WHERE message_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            JdbcUtils.setNullableString(ps, 1, status);
            JdbcUtils.setNullableString(ps, 2, message.getReferenceNumber());
            ps.setLong(3, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error updating chat message ID " + message.getMessageId() + ": " + e.getMessage(), e);
        }
    }

    private ChatMessage mapRow(ResultSet rs) throws SQLException {
        long messageId = rs.getLong("message_id");
        long senderUserId = rs.getLong("sender_user_id");
        long receiverUserId = rs.getLong("receiver_user_id");
        String text = rs.getString("message_text");
        boolean isPaymentRequest = rs.getBoolean("is_payment_request");
        BigDecimal requestAmount = rs.getBigDecimal("request_amount");
        String requestStatus = rs.getString("request_status");
        String referenceNumber = rs.getString("reference_number");
        LocalDateTime createdAt = JdbcUtils.getNullableLocalDateTime(rs, "created_at");

        return new ChatMessage(
                IdConverter.toString(messageId),
                IdConverter.toString(senderUserId),
                IdConverter.toString(receiverUserId),
                text,
                createdAt,
                isPaymentRequest,
                requestAmount,
                requestStatus,
                referenceNumber
        );
    }
}
