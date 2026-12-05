package fintrack.model;

import java.time.LocalDateTime;

/**
 * Single-use, time-limited security authorization token.
 * Enforces authorization within the service layer.
 */
public class SecurityToken {
    private final String token;
    private final String userId;
    private final String operationType;
    private final LocalDateTime expiry;
    private boolean used;

    public SecurityToken(String token, String userId, String operationType, LocalDateTime expiry) {
        this.token = token;
        this.userId = userId;
        this.operationType = operationType;
        this.expiry = expiry;
        this.used = false;
    }

    public String getToken() {
        return token;
    }

    public String getUserId() {
        return userId;
    }

    public String getOperationType() {
        return operationType;
    }

    public LocalDateTime getExpiry() {
        return expiry;
    }

    public synchronized boolean isUsed() {
        return used;
    }

    public synchronized void markUsed() {
        this.used = true;
    }

    public boolean isValid(String expectedUserId, String expectedOp) {
        if (used) return false;
        if (LocalDateTime.now().isAfter(expiry)) return false;
        if (!userId.equals(expectedUserId)) return false;
        return operationType.equalsIgnoreCase(expectedOp);
    }
}

