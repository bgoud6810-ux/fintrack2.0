package fintrack.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a peer-to-peer or merchant payment request.
 * Aligned with MySQL fintrack_new.payment_requests schema.
 */
public class PaymentRequest {
    private final String requestId;
    private final String requesterAccountId; // BIGINT NOT NULL
    private final String payerAccountId;     // BIGINT NOT NULL
    private final BigDecimal amount;          // DECIMAL(15,2) NOT NULL
    private String status;                    // VARCHAR(20) NOT NULL DEFAULT 'PENDING'
    private String settledTransactionId;      // BIGINT NULL
    private LocalDateTime expiresAt;          // TIMESTAMP NULL
    private LocalDateTime createdAt;          // TIMESTAMP DEFAULT CURRENT_TIMESTAMP

    public PaymentRequest(String requestId, String requesterAccountId, String payerAccountId,
                          BigDecimal amount, String status, String settledTransactionId,
                          LocalDateTime expiresAt, LocalDateTime createdAt) {
        this.requestId = requestId;
        this.requesterAccountId = requesterAccountId;
        this.payerAccountId = payerAccountId;
        this.amount = amount;
        this.status = status != null ? status : "PENDING";
        this.settledTransactionId = settledTransactionId;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
    }

    public PaymentRequest(String requesterAccountId, String payerAccountId, BigDecimal amount, LocalDateTime expiresAt) {
        this(null, requesterAccountId, payerAccountId, amount, "PENDING", null, expiresAt, LocalDateTime.now());
    }

    public String getRequestId() {
        return requestId;
    }

    public String getRequesterAccountId() {
        return requesterAccountId;
    }

    public String getPayerAccountId() {
        return payerAccountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getSettledTransactionId() {
        return settledTransactionId;
    }

    public void setSettledTransactionId(String settledTransactionId) {
        this.settledTransactionId = settledTransactionId;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isPending() {
        return "PENDING".equalsIgnoreCase(status);
    }

    public boolean isExpired() {
        return expiresAt != null && LocalDateTime.now().isAfter(expiresAt);
    }
}

