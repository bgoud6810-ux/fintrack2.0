package fintrack.model;

/**
 * Defines the classification of transactions.
 * Only EXPENSE transactions count as genuine consumption spending.
 */
public enum TransactionType {
    EXPENSE("Consumption Expense", true),
    TRANSFER("Peer Transfer", false),
    RECEIVED("Received Money", false),
    DEPOSIT("Account Deposit", false),
    WITHDRAWAL("Cash Withdrawal", false);

    private final String displayName;
    private final boolean isConsumption;

    TransactionType(String displayName, boolean isConsumption) {
        this.displayName = displayName;
        this.isConsumption = isConsumption;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isConsumption() {
        return isConsumption;
    }
}
