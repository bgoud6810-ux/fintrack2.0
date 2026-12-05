package fintrack.model;

/**
 * Standard spending and activity categories in FinTrack.
 */
public enum TransactionCategory {
    FOOD("Food & Dining", "#FF7675"),
    TRANSPORT("Transport & Fuel", "#74B9FF"),
    SHOPPING("Shopping & Retail", "#A29BFE"),
    BILLS("Bills & Utilities", "#FDCB6E"),
    EDUCATION("Education & Courses", "#00CEC9"),
    ENTERTAINMENT("Entertainment & Movies", "#E84393"),
    PERSONAL("Personal Care", "#55EFC4"),
    OTHER("Other Expenses", "#B2BEC3"),
    TRANSFER("Fund Transfer", "#6C5CE7"),
    DEPOSIT("Wallet Deposit", "#00B894"),
    WITHDRAWAL("Cash Withdrawal", "#D63031");

    private final String displayName;
    private final String hexColor;

    TransactionCategory(String displayName, String hexColor) {
        this.displayName = displayName;
        this.hexColor = hexColor;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getHexColor() {
        return hexColor;
    }
}
