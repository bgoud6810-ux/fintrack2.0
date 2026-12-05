package fintrack.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a user's financial account and balance.
 * Aligned with MySQL fintrack_new.accounts schema.
 * Note: Each account belongs to exactly one user; a user has 0 or 1 account (user_id is UNIQUE).
 */
public class Account {
    private final String accountId;
    private final String userId;
    private final String accountNumber;
    private BigDecimal balance;
    private final String currency;
    private LocalDateTime createdAt;

    public Account(String accountId, String userId, String accountNumber, BigDecimal initialBalance, String currency) {
        this(accountId, userId, accountNumber, initialBalance, currency, LocalDateTime.now());
    }

    public Account(String accountId, String userId, String accountNumber, BigDecimal initialBalance, String currency, LocalDateTime createdAt) {
        this.accountId = accountId;
        this.userId = userId;
        this.accountNumber = accountNumber;
        this.balance = initialBalance;
        this.currency = currency != null ? currency : "INR";
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
    }

    public String getAccountId() {
        return accountId;
    }

    public String getUserId() {
        return userId;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public synchronized BigDecimal getBalance() {
        return balance;
    }

    public synchronized void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public synchronized boolean deduct(BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) return false;
        if (balance.compareTo(amount) >= 0) {
            balance = balance.subtract(amount);
            return true;
        }
        return false;
    }

    public synchronized void credit(BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) > 0) {
            balance = balance.add(amount);
        }
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
