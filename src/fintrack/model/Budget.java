package fintrack.model;

import java.math.BigDecimal;

/**
 * Represents a spending budget allocated to a specific category.
 */
public class Budget {
    private final String budgetId;
    private final String userId;
    private final TransactionCategory category;
    private BigDecimal allocatedAmount;
    private final String period; // e.g. "2026-11"

    public Budget(String budgetId, String userId, TransactionCategory category, BigDecimal allocatedAmount, String period) {
        this.budgetId = budgetId;
        this.userId = userId;
        this.category = category;
        this.allocatedAmount = allocatedAmount;
        this.period = period;
    }

    public String getBudgetId() {
        return budgetId;
    }

    public String getUserId() {
        return userId;
    }

    public TransactionCategory getCategory() {
        return category;
    }

    public BigDecimal getAllocatedAmount() {
        return allocatedAmount;
    }

    public void setAllocatedAmount(BigDecimal allocatedAmount) {
        this.allocatedAmount = allocatedAmount;
    }

    public String getPeriod() {
        return period;
    }
}

