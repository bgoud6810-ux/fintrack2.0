package fintrack.dao.jdbc;

import fintrack.dao.SpendingLimitDao;
import fintrack.model.SpendingAlert;
import fintrack.model.SpendingLimit;
import fintrack.model.SpendingLimitType;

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
 * JDBC implementation of SpendingLimitDao aligned with MySQL fintrack_new.spending_limits
 * and fintrack_new.spending_alerts schemas:
 *
 * spending_limits:
 * - limit_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - account_id BIGINT NOT NULL (FK to accounts.account_id)
 * - period_type ENUM('DAILY','WEEKLY','MONTHLY') NOT NULL
 * - limit_amount DECIMAL(15,2) NOT NULL
 * - updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
 *
 * spending_alerts:
 * - alert_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - user_id BIGINT NOT NULL (FK to users.user_id)
 * - limit_type ENUM('DAILY','WEEKLY','MONTHLY') NOT NULL
 * - threshold_percent INT NOT NULL (50, 80, 100, 101)
 * - current_spent DECIMAL(15,2) NOT NULL
 * - limit_amount DECIMAL(15,2) NOT NULL
 * - alert_message VARCHAR(255) NOT NULL
 * - period_identifier VARCHAR(32) NOT NULL
 * - created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
 */
public class JdbcSpendingLimitDao implements SpendingLimitDao {

    private static final String SELECT_BASE =
            "SELECT sl.limit_id, sl.account_id, sl.period_type, sl.limit_amount, " +
            "       sl.updated_at, a.user_id " +
            "FROM spending_limits sl " +
            "LEFT JOIN accounts a ON sl.account_id = a.account_id ";

    private final ConnectionSupplier connectionSupplier;

    public JdbcSpendingLimitDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcSpendingLimitDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validateSpendingLimit(SpendingLimit limit) {
        if (limit == null) {
            throw new IllegalArgumentException("SpendingLimit cannot be null.");
        }
        if (limit.getLimitAmount() == null || limit.getLimitAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Spending limit amount must be positive.");
        }
        if (limit.getLimitType() == null && (limit.getPeriodType() == null || limit.getPeriodType().trim().isEmpty())) {
            throw new IllegalArgumentException("Spending limit period_type cannot be null.");
        }
    }

    private static String toPeriodType(SpendingLimit limit) {
        if (limit.getLimitType() != null) {
            return limit.getLimitType().name();
        }
        if (limit.getPeriodType() != null) {
            String pt = limit.getPeriodType().trim().toUpperCase();
            SpendingLimitType.valueOf(pt); // Validate against enum
            return pt;
        }
        return "MONTHLY";
    }

    private static SpendingLimitType fromPeriodType(String periodTypeStr) {
        if (periodTypeStr == null) {
            return SpendingLimitType.MONTHLY;
        }
        try {
            return SpendingLimitType.valueOf(periodTypeStr.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return SpendingLimitType.MONTHLY;
        }
    }

    private long resolveAccountId(Connection conn, SpendingLimit limit) throws SQLException {
        if (limit.getAccountId() != null && !limit.getAccountId().trim().isEmpty()) {
            return IdConverter.toLong(limit.getAccountId(), "account_id");
        }
        if (limit.getUserId() != null && !limit.getUserId().trim().isEmpty()) {
            long userId = IdConverter.toLong(limit.getUserId(), "user_id");
            String sql = "SELECT account_id FROM accounts WHERE user_id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getLong("account_id");
                    }
                }
            }
            throw new IllegalArgumentException("No account found for user ID: " + limit.getUserId());
        }
        throw new IllegalArgumentException("Spending limit must specify an account_id or resolvable user_id.");
    }

    @Override
    public Optional<SpendingLimit> findById(String limitId) {
        Long id = IdConverter.toNullableLong(limitId, "limit_id");
        if (id == null) {
            return Optional.empty();
        }

        String sql = SELECT_BASE + "WHERE sl.limit_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findById for spending limit ID " + limitId + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<SpendingLimit> findByAccountId(String accountId) {
        Long aid = IdConverter.toNullableLong(accountId, "account_id");
        if (aid == null) {
            return Collections.emptyList();
        }

        String sql = SELECT_BASE +
                     "WHERE sl.account_id = ? " +
                     "ORDER BY sl.period_type ASC, sl.limit_id DESC";

        List<SpendingLimit> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, aid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByAccountId for account ID " + accountId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public Optional<SpendingLimit> findByAccountIdAndType(String accountId, SpendingLimitType type) {
        Long aid = IdConverter.toNullableLong(accountId, "account_id");
        if (aid == null || type == null) {
            return Optional.empty();
        }

        String sql = SELECT_BASE + "WHERE sl.account_id = ? AND sl.period_type = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, aid);
            ps.setString(2, type.name());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByAccountIdAndType: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<SpendingLimit> findByUserId(String userId) {
        Long uid = IdConverter.toNullableLong(userId, "user_id");
        if (uid == null) {
            return Collections.emptyList();
        }

        String sql = SELECT_BASE +
                     "WHERE a.user_id = ? " +
                     "ORDER BY sl.period_type ASC, sl.limit_id DESC";

        List<SpendingLimit> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, uid);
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
    public Optional<SpendingLimit> findByUserIdAndType(String userId, SpendingLimitType type) {
        Long uid = IdConverter.toNullableLong(userId, "user_id");
        if (uid == null || type == null) {
            return Optional.empty();
        }

        String sql = SELECT_BASE + "WHERE a.user_id = ? AND sl.period_type = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, uid);
            ps.setString(2, type.name());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByUserIdAndType: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public void save(SpendingLimit limit) {
        validateSpendingLimit(limit);
        String periodType = toPeriodType(limit);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime updatedAt = limit.getUpdatedAt() != null ? limit.getUpdatedAt() : now;

        try (Connection conn = connectionSupplier.getConnection()) {
            long accountId = resolveAccountId(conn, limit);

            String sql = "INSERT INTO spending_limits (account_id, period_type, limit_amount, updated_at) " +
                         "VALUES (?, ?, ?, ?)";

            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, accountId);
                ps.setString(2, periodType);
                ps.setBigDecimal(3, limit.getLimitAmount());
                JdbcUtils.setNullableTimestamp(ps, 4, updatedAt);

                ps.executeUpdate();

                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        long genId = keys.getLong(1);
                    }
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving spending limit: " + e.getMessage(), e);
        }
    }

    @Override
    public void update(SpendingLimit limit) {
        if (limit == null) {
            throw new IllegalArgumentException("SpendingLimit cannot be null.");
        }
        long limitId = IdConverter.toLong(limit.getLimitId(), "limit_id");
        if (limit.getLimitAmount() == null || limit.getLimitAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Spending limit amount must be positive.");
        }
        LocalDateTime now = LocalDateTime.now();

        String sql = "UPDATE spending_limits SET limit_amount = ?, updated_at = ? WHERE limit_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setBigDecimal(1, limit.getLimitAmount());
            JdbcUtils.setNullableTimestamp(ps, 2, now);
            ps.setLong(3, limitId);

            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error updating spending limit ID " + limit.getLimitId() + ": " + e.getMessage(), e);
        }
    }

    @Override
    public boolean deleteByAccountIdAndType(String accountId, SpendingLimitType type) {
        Long aid = IdConverter.toNullableLong(accountId, "account_id");
        if (aid == null || type == null) {
            return false;
        }
        String sql = "DELETE FROM spending_limits WHERE account_id = ? AND period_type = ?";
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, aid);
            ps.setString(2, type.name());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Error deleting spending limit: " + e.getMessage(), e);
        }
    }

    @Override
    public void saveAlert(SpendingAlert alert) {
        if (alert == null) {
            return;
        }
        long userId = IdConverter.toLong(alert.getUserId(), "user_id");
        if (alert.getLimitType() == null) {
            throw new IllegalArgumentException("SpendingAlert limit_type cannot be null.");
        }
        String msg = alert.getMessage() != null ? alert.getMessage() : "";
        if (msg.length() > 255) {
            msg = msg.substring(0, 255);
        }
        String periodId = alert.getPeriodIdentifier() != null ? alert.getPeriodIdentifier() : "";
        if (periodId.length() > 32) {
            periodId = periodId.substring(0, 32);
        }
        LocalDateTime createdAt = alert.getTimestamp() != null ? alert.getTimestamp() : LocalDateTime.now();

        String sql = "INSERT INTO spending_alerts (user_id, limit_type, threshold_percent, current_spent, " +
                     "limit_amount, alert_message, period_identifier, created_at) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, userId);
            ps.setString(2, alert.getLimitType().name());
            ps.setInt(3, alert.getThresholdPercent());
            ps.setBigDecimal(4, alert.getCurrentSpent() != null ? alert.getCurrentSpent() : BigDecimal.ZERO);
            ps.setBigDecimal(5, alert.getLimitAmount());
            ps.setString(6, msg);
            ps.setString(7, periodId);
            JdbcUtils.setNullableTimestamp(ps, 8, createdAt);

            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    keys.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving spending alert: " + e.getMessage(), e);
        }
    }

    @Override
    public List<SpendingAlert> findAlertsByUserId(String userId) {
        Long uid = IdConverter.toNullableLong(userId, "user_id");
        if (uid == null) {
            return Collections.emptyList();
        }

        String sql = "SELECT alert_id, user_id, limit_type, threshold_percent, current_spent, " +
                     "       limit_amount, alert_message, period_identifier, created_at " +
                     "FROM spending_alerts WHERE user_id = ? " +
                     "ORDER BY created_at DESC, alert_id DESC";

        List<SpendingAlert> list = new ArrayList<>();
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, uid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long alertId = rs.getLong("alert_id");
                    long rowUid = rs.getLong("user_id");
                    SpendingLimitType limitType = fromPeriodType(rs.getString("limit_type"));
                    int thresholdPercent = rs.getInt("threshold_percent");
                    BigDecimal currentSpent = rs.getBigDecimal("current_spent");
                    BigDecimal limitAmount = rs.getBigDecimal("limit_amount");
                    String alertMessage = rs.getString("alert_message");
                    String periodIdentifier = rs.getString("period_identifier");
                    LocalDateTime createdAt = JdbcUtils.getNullableLocalDateTime(rs, "created_at");

                    list.add(new SpendingAlert(
                            IdConverter.toString(alertId),
                            IdConverter.toString(rowUid),
                            limitType,
                            thresholdPercent,
                            currentSpent,
                            limitAmount,
                            alertMessage,
                            createdAt,
                            periodIdentifier
                    ));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving spending alerts for user ID " + userId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public boolean hasAlertBeenIssued(String userId, SpendingLimitType type, int thresholdPercent, String periodIdentifier) {
        Long uid = IdConverter.toNullableLong(userId, "user_id");
        if (uid == null || type == null || periodIdentifier == null) {
            return false;
        }

        String sql = "SELECT 1 FROM spending_alerts " +
                     "WHERE user_id = ? AND limit_type = ? AND threshold_percent = ? AND period_identifier = ? " +
                     "LIMIT 1";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, uid);
            ps.setString(2, type.name());
            ps.setInt(3, thresholdPercent);
            ps.setString(4, periodIdentifier);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error checking issued spending alert: " + e.getMessage(), e);
        }
    }

    private SpendingLimit mapRow(ResultSet rs) throws SQLException {
        long limitId = rs.getLong("limit_id");
        long accountId = rs.getLong("account_id");
        String periodTypeStr = rs.getString("period_type");
        BigDecimal limitAmount = rs.getBigDecimal("limit_amount");
        LocalDateTime updatedAt = JdbcUtils.getNullableLocalDateTime(rs, "updated_at");

        Long userIdLong = JdbcUtils.getNullableLong(rs, "user_id");
        String userId = IdConverter.toNullableString(userIdLong);

        SpendingLimitType limitType = fromPeriodType(periodTypeStr);

        return new SpendingLimit(
                IdConverter.toString(limitId),
                IdConverter.toString(accountId),
                userId,
                limitType,
                limitAmount,
                updatedAt
        );
    }
}

