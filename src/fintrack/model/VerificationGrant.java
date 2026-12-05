package fintrack.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a scoped verification grant authorizing sensitive financial operations.
 * Aligned with MySQL fintrack_new.verification_grants schema.
 */
public class VerificationGrant {
    private final String grantId;
    private final String sessionId;           // BIGINT NOT NULL
    private final String userId;              // BIGINT NOT NULL
    private final String grantTokenHash;      // CHAR(64) NOT NULL UNIQUE (SHA-256 hex string)
    private final String actionType;          // VARCHAR(60) NOT NULL
    private String recipientAccountId;        // BIGINT NULL
    private String paymentRequestId;          // BIGINT NULL
    private BigDecimal amount;                // DECIMAL(15,2) NULL
    private String resourceReference;         // VARCHAR(100) NULL
    private LocalDateTime issuedAt;           // TIMESTAMP DEFAULT CURRENT_TIMESTAMP
    private LocalDateTime expiresAt;          // TIMESTAMP NOT NULL
    private LocalDateTime consumedAt;         // TIMESTAMP NULL

    public VerificationGrant(String grantId, String sessionId, String userId, String grantTokenHash,
                             String actionType, String recipientAccountId, String paymentRequestId,
                             BigDecimal amount, String resourceReference, LocalDateTime issuedAt,
                             LocalDateTime expiresAt, LocalDateTime consumedAt) {
        this.grantId = grantId;
        this.sessionId = sessionId;
        this.userId = userId;
        this.grantTokenHash = grantTokenHash;
        this.actionType = actionType;
        this.recipientAccountId = recipientAccountId;
        this.paymentRequestId = paymentRequestId;
        this.amount = amount;
        this.resourceReference = resourceReference;
        this.issuedAt = issuedAt != null ? issuedAt : LocalDateTime.now();
        this.expiresAt = expiresAt;
        this.consumedAt = consumedAt;
    }

    public VerificationGrant(String sessionId, String userId, String grantTokenHash,
                             String actionType, LocalDateTime expiresAt) {
        this(null, sessionId, userId, grantTokenHash, actionType, null, null, null, null,
                LocalDateTime.now(), expiresAt, null);
    }

    public static boolean isValidTokenHash(String tokenHash) {
        return tokenHash != null && tokenHash.length() == 64 && tokenHash.matches("^[0-9a-fA-F]{64}$");
    }

    public String getGrantId() {
        return grantId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getUserId() {
        return userId;
    }

    public String getGrantTokenHash() {
        return grantTokenHash;
    }

    public String getActionType() {
        return actionType;
    }

    public String getRecipientAccountId() {
        return recipientAccountId;
    }

    public void setRecipientAccountId(String recipientAccountId) {
        this.recipientAccountId = recipientAccountId;
    }

    public String getPaymentRequestId() {
        return paymentRequestId;
    }

    public void setPaymentRequestId(String paymentRequestId) {
        this.paymentRequestId = paymentRequestId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getResourceReference() {
        return resourceReference;
    }

    public void setResourceReference(String resourceReference) {
        this.resourceReference = resourceReference;
    }

    public LocalDateTime getIssuedAt() {
        return issuedAt;
    }

    public void setIssuedAt(LocalDateTime issuedAt) {
        this.issuedAt = issuedAt;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getConsumedAt() {
        return consumedAt;
    }

    public void setConsumedAt(LocalDateTime consumedAt) {
        this.consumedAt = consumedAt;
    }

    public void markConsumed() {
        this.consumedAt = LocalDateTime.now();
    }

    public boolean isValid() {
        return consumedAt == null && expiresAt != null && LocalDateTime.now().isBefore(expiresAt);
    }
}
