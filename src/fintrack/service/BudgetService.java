package fintrack.service;

import fintrack.dao.BudgetDao;
import fintrack.dao.TransactionDao;
import fintrack.model.Budget;
import fintrack.model.Transaction;
import fintrack.model.TransactionCategory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Manages category budgets and calculates consumption usage against allocated budgets.
 */
public class BudgetService {

    private final BudgetDao budgetDao;
    private final TransactionDao transactionDao;

    public BudgetService(BudgetDao budgetDao, TransactionDao transactionDao) {
        this.budgetDao = budgetDao;
        this.transactionDao = transactionDao;
    }

    public static class CategoryBudgetStatus {
        private final TransactionCategory category;
        private final BigDecimal allocated;
        private final BigDecimal spent;
        private final BigDecimal remaining;
        private final double percentageUsed;

        public CategoryBudgetStatus(TransactionCategory category, BigDecimal allocated, BigDecimal spent, BigDecimal remaining, double percentageUsed) {
            this.category = category;
            this.allocated = allocated;
            this.spent = spent;
            this.remaining = remaining;
            this.percentageUsed = percentageUsed;
        }

        public TransactionCategory getCategory() {
            return category;
        }

        public BigDecimal getAllocated() {
            return allocated;
        }

        public BigDecimal getSpent() {
            return spent;
        }

        public BigDecimal getRemaining() {
            return remaining;
        }

        public double getPercentageUsed() {
            return percentageUsed;
        }
    }

    public List<CategoryBudgetStatus> getMonthlyBudgetStatuses(String userId) {
        String period = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        List<Budget> userBudgets = budgetDao.findByUserIdAndPeriod(userId, period);

        LocalDateTime startOfMonth = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime endOfMonth = LocalDateTime.now();

        // Get actual consumption spending per category for this month
        Map<TransactionCategory, BigDecimal> spentMap = new EnumMap<>(TransactionCategory.class);
        for (Transaction t : transactionDao.findByUserId(userId)) {
            if (t.getStatus() != null && !"SUCCESS".equalsIgnoreCase(t.getStatus())) {
                continue;
            }
            if (Objects.equals(userId, t.getSenderUserId()) && t.isConsumptionExpense()) {
                if (!t.getTimestamp().isBefore(startOfMonth) && !t.getTimestamp().isAfter(endOfMonth)) {
                    spentMap.put(t.getCategory(), spentMap.getOrDefault(t.getCategory(), BigDecimal.ZERO).add(t.getAmount()));
                }
            }
        }

        List<CategoryBudgetStatus> result = new ArrayList<>();
        for (Budget b : userBudgets) {
            BigDecimal spent = spentMap.getOrDefault(b.getCategory(), BigDecimal.ZERO);
            BigDecimal remaining = b.getAllocatedAmount().subtract(spent);
            if (remaining.compareTo(BigDecimal.ZERO) < 0) remaining = BigDecimal.ZERO;

            double pct = 0;
            if (b.getAllocatedAmount().compareTo(BigDecimal.ZERO) > 0) {
                pct = spent.divide(b.getAllocatedAmount(), 4, RoundingMode.HALF_UP).doubleValue() * 100.0;
            }

            result.add(new CategoryBudgetStatus(b.getCategory(), b.getAllocatedAmount(), spent, remaining, pct));
        }

        return result;
    }

    public void setCategoryBudget(String userId, TransactionCategory category, BigDecimal amount) {
        String period = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        Optional<Budget> existing = budgetDao.findByUserIdCategoryAndPeriod(userId, category, period);
        if (existing.isPresent()) {
            Budget b = existing.get();
            b.setAllocatedAmount(amount);
            budgetDao.update(b);
        } else {
            Budget b = new Budget(UUID.randomUUID().toString(), userId, category, amount, period);
            budgetDao.save(b);
        }
    }
}

