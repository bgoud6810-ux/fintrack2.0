package fintrack.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a financial movement record in FinTrack.
 * Aligned with MySQL fintrack_new.transactions schema.
 * Supports nullable sender_account_id (deposits) and receiver_account_id (withdrawals).
 */
public class Transaction {
    private final String transactionId;
    private String senderAccountId;   // BIGINT NULL in DB
    private String receiverAccountId; // BIGINT NULL in DB
    private final BigDecimal amount;  // DECIMAL(15,2)
    private final TransactionType type; // VARCHAR(20)
    private String note;              // mapped to description VARCHAR(255)
    private String status;            // VARCHAR(20) DEFAULT 'SUCCESS'
    private final String idempotencyKey; // VARCHAR(128) UNIQUE NULL
    private final LocalDateTime timestamp; // TIMESTAMP DEFAULT CURRENT_TIMESTAMP

    // Existing application/UI attributes preserved for backward compatibility
    private final String referenceNumber;
    private final String senderUserId;
    private final String receiverUserId;
    private final String senderName;
    private final String receiverName;
    private final TransactionCategory category;

    /**
     * Backward-compatible constructor for existing UI and services.
     */
    public Transaction(String transactionId, String referenceNumber, String senderUserId, String receiverUserId,
                       String senderName, String receiverName, BigDecimal amount, TransactionType type,
                       TransactionCategory category, LocalDateTime timestamp, String note, String status,
                       String idempotencyKey) {
        this.transactionId = transactionId;
        this.referenceNumber = referenceNumber;
        this.senderUserId = senderUserId;
        this.receiverUserId = receiverUserId;
        this.senderName = senderName;
        this.receiverName = receiverName;
        this.amount = amount;
        this.type = type;
        this.category = category;
        this.timestamp = timestamp != null ? timestamp : LocalDateTime.now();
        this.note = note != null ? (note.length() > 255 ? note.substring(0, 255) : note) : "";
        this.status = status != null ? status : "SUCCESS";
        this.idempotencyKey = idempotencyKey;
        this.senderAccountId = null;
        this.receiverAccountId = null;
    }

    /**
     * Schema-aligned constructor supporting sender_account_id and receiver_account_id.
     */
    public Transaction(String transactionId, String senderAccountId, String receiverAccountId,
                       BigDecimal amount, TransactionType type, String description,
                       String status, String idempotencyKey, LocalDateTime timestamp,
                       String referenceNumber, String senderUserId, String receiverUserId,
                       String senderName, String receiverName, TransactionCategory category) {
        this.transactionId = transactionId;
        this.senderAccountId = senderAccountId;
        this.receiverAccountId = receiverAccountId;
        this.amount = amount;
        this.type = type;
        this.note = description != null ? (description.length() > 255 ? description.substring(0, 255) : description) : "";
        this.status = status != null ? status : "SUCCESS";
        this.idempotencyKey = idempotencyKey;
        this.timestamp = timestamp != null ? timestamp : LocalDateTime.now();
        this.referenceNumber = referenceNumber;
        this.senderUserId = senderUserId;
        this.receiverUserId = receiverUserId;
        this.senderName = senderName;
        this.receiverName = receiverName;
        this.category = category;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public String getSenderAccountId() {
        return senderAccountId;
    }

    public void setSenderAccountId(String senderAccountId) {
        this.senderAccountId = senderAccountId;
    }

    public String getReceiverAccountId() {
        return receiverAccountId;
    }

    public void setReceiverAccountId(String receiverAccountId) {
        this.receiverAccountId = receiverAccountId;
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public String getSenderUserId() {
        return senderUserId;
    }

    public String getReceiverUserId() {
        return receiverUserId;
    }

    public String getSenderName() {
        return senderName;
    }

    public String getReceiverName() {
        return receiverName;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public TransactionType getType() {
        return type;
    }

    public TransactionCategory getCategory() {
        return category;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note != null ? (note.length() > 255 ? note.substring(0, 255) : note) : "";
    }

    public String getDescription() {
        return note;
    }

    public void setDescription(String description) {
        setNote(description);
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public boolean isConsumptionExpense() {
        return type == TransactionType.EXPENSE;
    }
}
