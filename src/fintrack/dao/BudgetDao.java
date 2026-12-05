package fintrack.dao;

import fintrack.model.Budget;
import fintrack.model.TransactionCategory;
import java.util.List;
import java.util.Optional;

public interface BudgetDao {
    List<Budget> findByUserIdAndPeriod(String userId, String period);
    Optional<Budget> findByUserIdCategoryAndPeriod(String userId, TransactionCategory category, String period);
    void save(Budget budget);
    void update(Budget budget);
}

