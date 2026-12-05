package fintrack.dao.jdbc;

import fintrack.dao.PaymentRequestDao;
import fintrack.model.PaymentRequest;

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
 * JDBC implementation of PaymentRequestDao aligned with MySQL
 * fintrack_new.payment_requests schema:
 * - request_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - requester_account_id BIGINT NOT NULL (FK to accounts.account_id)
 * - payer_account_id BIGINT NOT NULL (FK to accounts.account_id)
 * - amount DECIMAL(15,2) NOT NULL
 * - status ENUM('PENDING','PAID','REJECTED','EXPIRED') NOT NULL DEFAULT
 * 'PENDING'
 * - expires_at TIMESTAMP NOT NULL
 * - settled_transaction_id BIGINT NULL (FK to transactions.transaction_id)
 * - created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
 */
public class JdbcPaymentRequestDao implements PaymentRequestDao {

    private static final String SELECT_COLUMNS = "request_id, requester_account_id, payer_account_id, amount, " +
            "status, expires_at, settled_transaction_id, created_at";

    private final ConnectionSupplier connectionSupplier;

    public JdbcPaymentRequestDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcPaymentRequestDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validatePaymentRequest(PaymentRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("PaymentRequest cannot be null.");
        }
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Payment request amount must be positive.");
        }

        long requesterAccountId = IdConverter.toLong(request.getRequesterAccountId(), "requester_account_id");
        long payerAccountId = IdConverter.toLong(request.getPayerAccountId(), "payer_account_id");

        if (requesterAccountId == payerAccountId) {
            throw new IllegalArgumentException("Requester account and payer account cannot be the same.");
        }
    }

    private static String validateStatus(String status) {
        if (status == null || status.trim().isEmpty()) {
            return "PENDING";
        }
        String upper = status.trim().toUpperCase();
        switch (upper) {
            case "PENDING":
            case "PAID":
            case "REJECTED":
            case "EXPIRED":
                return upper;
            default:
                throw new IllegalArgumentException("Invalid payment request status: '" + status +
                        "'. Must be one of PENDING, PAID, REJECTED, EXPIRED.");
        }
    }

    @Override
    public void save(PaymentRequest request) {
        validatePaymentRequest(request);

        long requesterAccountId = IdConverter.toLong(request.getRequesterAccountId(), "requester_account_id");
        long payerAccountId = IdConverter.toLong(request.getPayerAccountId(), "payer_account_id");
        String status = validateStatus(request.getStatus());
        Long settledTxId = IdConverter.toNullableLong(request.getSettledTransactionId(), "settled_transaction_id");
        LocalDateTime expiresAt = request.getExpiresAt() != null ? request.getExpiresAt()
                : LocalDateTime.now().plusDays(7);
        LocalDateTime createdAt = request.getCreatedAt() != null ? request.getCreatedAt() : LocalDateTime.now();

        String sql = "INSERT INTO payment_requests (requester_account_id, payer_account_id, amount, " +
                "status, expires_at, settled_transaction_id, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, requesterAccountId);
            ps.setLong(2, payerAccountId);
            ps.setBigDecimal(3, request.getAmount());
            ps.setString(4, status);
            JdbcUtils.setNullableTimestamp(ps, 5, expiresAt);
            JdbcUtils.setNullableLong(ps, 6, settledTxId);
            JdbcUtils.setNullableTimestamp(ps, 7, createdAt);

            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long genId = keys.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving payment request: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<PaymentRequest> findById(String requestId) {
        Long id = IdConverter.toNullableLong(requestId, "request_id");
        if (id == null) {
            return Optional.empty();
        }

        String sql = "SELECT " + SELECT_COLUMNS + " FROM payment_requests WHERE request_id = ?";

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
                    "Error executing findById for payment request ID " + requestId + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<PaymentRequest> findByRequesterAccountId(String requesterAccountId) {
        Long aid = IdConverter.toNullableLong(requesterAccountId, "requester_account_id");
        if (aid == null) {
            return Collections.emptyList();
        }

        String sql = "SELECT " + SELECT_COLUMNS + " FROM payment_requests " +
                "WHERE requester_account_id = ? " +
                "ORDER BY created_at DESC, request_id DESC";

        List<PaymentRequest> list = new ArrayList<>();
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
                    "Error executing findByRequesterAccountId for " + requesterAccountId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<PaymentRequest> findByPayerAccountId(String payerAccountId) {
        Long aid = IdConverter.toNullableLong(payerAccountId, "payer_account_id");
        if (aid == null) {
            return Collections.emptyList();
        }

        String sql = "SELECT " + SELECT_COLUMNS + " FROM payment_requests " +
                "WHERE payer_account_id = ? " +
                "ORDER BY created_at DESC, request_id DESC";

        List<PaymentRequest> list = new ArrayList<>();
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
                    "Error executing findByPayerAccountId for " + payerAccountId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<PaymentRequest> findByAccountId(String accountId) {
        Long aid = IdConverter.toNullableLong(accountId, "account_id");
        if (aid == null) {
            return Collections.emptyList();
        }

        String sql = "SELECT " + SELECT_COLUMNS + " FROM payment_requests " +
                "WHERE requester_account_id = ? OR payer_account_id = ? " +
                "ORDER BY created_at DESC, request_id DESC";

        List<PaymentRequest> list = new ArrayList<>();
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
            throw new RuntimeException("Error executing findByAccountId for " + accountId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public void update(PaymentRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("PaymentRequest cannot be null.");
        }
        long id = IdConverter.toLong(request.getRequestId(), "request_id");
        String status = validateStatus(request.getStatus());
        Long settledTxId = IdConverter.toNullableLong(request.getSettledTransactionId(), "settled_transaction_id");

        String sql = "UPDATE payment_requests SET status = ?, settled_transaction_id = ?, expires_at = ? WHERE request_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, status);
            JdbcUtils.setNullableLong(ps, 2, settledTxId);
            JdbcUtils.setNullableTimestamp(ps, 3, request.getExpiresAt());
            ps.setLong(4, id);

            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException(
                    "Error updating payment request ID " + request.getRequestId() + ": " + e.getMessage(), e);
        }
    }

    private PaymentRequest mapRow(ResultSet rs) throws SQLException {
        long requestId = rs.getLong("request_id");
        long requesterAccountId = rs.getLong("requester_account_id");
        long payerAccountId = rs.getLong("payer_account_id");
        BigDecimal amount = rs.getBigDecimal("amount");
        String status = rs.getString("status");
        LocalDateTime expiresAt = JdbcUtils.getNullableLocalDateTime(rs, "expires_at");
        Long settledTxIdLong = JdbcUtils.getNullableLong(rs, "settled_transaction_id");
        LocalDateTime createdAt = JdbcUtils.getNullableLocalDateTime(rs, "created_at");

        return new PaymentRequest(
                IdConverter.toString(requestId),
                IdConverter.toString(requesterAccountId),
                IdConverter.toString(payerAccountId),
                amount,
                status,
                IdConverter.toNullableString(settledTxIdLong),
                expiresAt,
                createdAt);
    }
}
