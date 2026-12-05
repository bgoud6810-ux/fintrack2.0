package fintrack.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a spending limit configured on an account.
 * Aligned with MySQL fintrack_new.spending_limits schema.
 */
public class SpendingLimit {
    private final String limitId;
    private String accountId;
    private final String userId; // Retained for UI/in-memory compatibility
    private final SpendingLimitType limitType; // mapped to period_type VARCHAR(20)
    private BigDecimal limitAmount;
    private LocalDateTime updatedAt;

    public SpendingLimit(String limitId, String userId, SpendingLimitType limitType, BigDecimal limitAmount) {
        this(limitId, null, userId, limitType, limitAmount, LocalDateTime.now());
    }

    public SpendingLimit(String limitId, String accountId, String userId, SpendingLimitType limitType,
            BigDecimal limitAmount, LocalDateTime updatedAt) {
        this.limitId = limitId;
        this.accountId = accountId;
        this.userId = userId;
        this.limitType = limitType;
        this.limitAmount = limitAmount;
        this.updatedAt = updatedAt != null ? updatedAt : LocalDateTime.now();
    }

    public String getLimitId() {
        return limitId;
    }

    public String getAccountId() {
        return accountId;
    }

    public void setAccountId(String accountId) {
        this.accountId = accountId;
    }

    public String getUserId() {
        return userId;
    }

    public SpendingLimitType getLimitType() {
        return limitType;
    }

    public String getPeriodType() {
        return limitType != null ? limitType.name() : null;
    }

    public BigDecimal getLimitAmount() {
        return limitAmount;
    }

    public void setLimitAmount(BigDecimal limitAmount) {
        this.limitAmount = limitAmount;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
