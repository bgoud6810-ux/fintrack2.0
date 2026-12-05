package fintrack.model;

/**
 * Period scopes for spending limits.
 */
public enum SpendingLimitType {
    DAILY("Daily Limit"),
    WEEKLY("Weekly Limit"),
    MONTHLY("Monthly Limit");

    private final String displayName;

    SpendingLimitType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}

