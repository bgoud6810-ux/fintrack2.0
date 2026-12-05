package fintrack.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents an automatic spending alert generated when thresholds are crossed.
 */
public class SpendingAlert {
    private final String alertId;
    private final String userId;
    private final SpendingLimitType limitType;
    private final int thresholdPercent; // 50, 80, 100, 101 (exceeded)
    private final BigDecimal currentSpent;
    private final BigDecimal limitAmount;
    private final String message;
    private final LocalDateTime timestamp;
    private final String periodIdentifier; // e.g. "2026-11-10" for daily, "2026-W45" for weekly, "2026-11" for monthly

    public SpendingAlert(String alertId, String userId, SpendingLimitType limitType, int thresholdPercent,
                         BigDecimal currentSpent, BigDecimal limitAmount, String message,
                         LocalDateTime timestamp, String periodIdentifier) {
        this.alertId = alertId;
        this.userId = userId;
        this.limitType = limitType;
        this.thresholdPercent = thresholdPercent;
        this.currentSpent = currentSpent;
        this.limitAmount = limitAmount;
        this.message = message;
        this.timestamp = timestamp != null ? timestamp : LocalDateTime.now();
        this.periodIdentifier = periodIdentifier;
    }

    public String getAlertId() {
        return alertId;
    }

    public String getUserId() {
        return userId;
    }

    public SpendingLimitType getLimitType() {
        return limitType;
    }

    public int getThresholdPercent() {
        return thresholdPercent;
    }

    public BigDecimal getCurrentSpent() {
        return currentSpent;
    }

    public BigDecimal getLimitAmount() {
        return limitAmount;
    }

    public String getMessage() {
        return message;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public String getPeriodIdentifier() {
        return periodIdentifier;
    }
}

