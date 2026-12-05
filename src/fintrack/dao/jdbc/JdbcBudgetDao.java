package fintrack.dao.jdbc;

import fintrack.dao.BudgetDao;
import fintrack.model.Budget;
import fintrack.model.TransactionCategory;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of BudgetDao aligned with MySQL fintrack_new.budgets schema:
 * - budget_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - user_id BIGINT NOT NULL (FK to users.user_id)
 * - category ENUM('FOOD','TRANSPORT','SHOPPING','BILLS','EDUCATION','ENTERTAINMENT',
 *                 'PERSONAL','OTHER','TRANSFER','DEPOSIT','WITHDRAWAL') NOT NULL
 * - allocated_amount DECIMAL(15,2) NOT NULL
 * - period CHAR(7) NOT NULL (YYYY-MM)
 */
public class JdbcBudgetDao implements BudgetDao {

    private static final String SELECT_COLUMNS =
            "budget_id, user_id, category, allocated_amount, period";

    private final ConnectionSupplier connectionSupplier;

    public JdbcBudgetDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcBudgetDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validateBudget(Budget budget) {
        if (budget == null) {
            throw new IllegalArgumentException("Budget cannot be null.");
        }
        IdConverter.toLong(budget.getUserId(), "user_id");
        if (budget.getCategory() == null) {
            throw new IllegalArgumentException("Budget category cannot be null.");
        }
        if (budget.getAllocatedAmount() == null || budget.getAllocatedAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Budget allocated_amount cannot be negative.");
        }
        validatePeriod(budget.getPeriod());
    }

    private static String validatePeriod(String period) {
        if (period == null || !period.trim().matches("^\\d{4}-\\d{2}$")) {
            throw new IllegalArgumentException("Budget period must be in YYYY-MM format (got: " + period + ").");
        }
        return period.trim();
    }

    @Override
    public List<Budget> findByUserIdAndPeriod(String userId, String period) {
        Long uid = IdConverter.toNullableLong(userId, "user_id");
        if (uid == null || period == null || period.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String validPeriod = validatePeriod(period);

        String sql = "SELECT " + SELECT_COLUMNS + " FROM budgets WHERE user_id = ? AND period = ? ORDER BY category ASC";
        List<Budget> list = new ArrayList<>();

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, uid);
            ps.setString(2, validPeriod);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving budgets for user ID " + userId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public Optional<Budget> findByUserIdCategoryAndPeriod(String userId, TransactionCategory category, String period) {
        Long uid = IdConverter.toNullableLong(userId, "user_id");
        if (uid == null || category == null || period == null || period.trim().isEmpty()) {
            return Optional.empty();
        }
        String validPeriod = validatePeriod(period);

        String sql = "SELECT " + SELECT_COLUMNS + " FROM budgets WHERE user_id = ? AND category = ? AND period = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, uid);
            ps.setString(2, category.name());
            ps.setString(3, validPeriod);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error retrieving budget by category and period: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public void save(Budget budget) {
        validateBudget(budget);
        long uid = IdConverter.toLong(budget.getUserId(), "user_id");
        String period = validatePeriod(budget.getPeriod());

        String sql = "INSERT INTO budgets (user_id, category, allocated_amount, period) " +
                     "VALUES (?, ?, ?, ?) " +
                     "ON DUPLICATE KEY UPDATE allocated_amount = VALUES(allocated_amount)";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, uid);
            ps.setString(2, budget.getCategory().name());
            ps.setBigDecimal(3, budget.getAllocatedAmount());
            ps.setString(4, period);

            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    keys.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving budget: " + e.getMessage(), e);
        }
    }

    @Override
    public void update(Budget budget) {
        validateBudget(budget);
        long budgetId = IdConverter.toLong(budget.getBudgetId(), "budget_id");

        String sql = "UPDATE budgets SET allocated_amount = ? WHERE budget_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setBigDecimal(1, budget.getAllocatedAmount());
            ps.setLong(2, budgetId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error updating budget ID " + budget.getBudgetId() + ": " + e.getMessage(), e);
        }
    }

    public boolean delete(String budgetId, String userId) {
        Long id = IdConverter.toNullableLong(budgetId, "budget_id");
        Long uid = IdConverter.toNullableLong(userId, "user_id");
        if (id == null || uid == null) {
            return false;
        }
        String sql = "DELETE FROM budgets WHERE budget_id = ? AND user_id = ?";
        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.setLong(2, uid);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Error deleting budget ID " + budgetId + ": " + e.getMessage(), e);
        }
    }

    private Budget mapRow(ResultSet rs) throws SQLException {
        long budgetId = rs.getLong("budget_id");
        long userId = rs.getLong("user_id");
        String catStr = rs.getString("category");
        BigDecimal allocated = rs.getBigDecimal("allocated_amount");
        String period = rs.getString("period");

        TransactionCategory category;
        try {
            category = TransactionCategory.valueOf(catStr.trim().toUpperCase());
        } catch (Exception e) {
            category = TransactionCategory.OTHER;
        }

        return new Budget(
                IdConverter.toString(budgetId),
                IdConverter.toString(userId),
                category,
                allocated,
                period
        );
    }
}
