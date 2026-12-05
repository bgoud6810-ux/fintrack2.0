package fintrack.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Digital receipt model for successful transactions.
 */
public class Receipt {
    private final String referenceNumber;
    private final String transactionId;
    private final String senderName;
    private final String receiverName;
    private final String senderPaymentId;
    private final String receiverPaymentId;
    private final BigDecimal amount;
    private final BigDecimal fee;
    private final BigDecimal total;
    private final TransactionCategory category;
    private final String note;
    private final LocalDateTime timestamp;
    private final String paymentMethod;
    private final String status;

    public Receipt(String referenceNumber, String transactionId, String senderName, String receiverName,
                   String senderPaymentId, String receiverPaymentId, BigDecimal amount, BigDecimal fee,
                   TransactionCategory category, String note, LocalDateTime timestamp,
                   String paymentMethod, String status) {
        this.referenceNumber = referenceNumber;
        this.transactionId = transactionId;
        this.senderName = senderName;
        this.receiverName = receiverName;
        this.senderPaymentId = senderPaymentId;
        this.receiverPaymentId = receiverPaymentId;
        this.amount = amount;
        this.fee = fee != null ? fee : BigDecimal.ZERO;
        this.total = amount.add(this.fee);
        this.category = category;
        this.note = note != null ? note : "";
        this.timestamp = timestamp != null ? timestamp : LocalDateTime.now();
        this.paymentMethod = paymentMethod != null ? paymentMethod : "FinTrack Direct";
        this.status = status != null ? status : "SUCCESS";
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public String getSenderName() {
        return senderName;
    }

    public String getReceiverName() {
        return receiverName;
    }

    public String getSenderPaymentId() {
        return senderPaymentId;
    }

    public String getReceiverPaymentId() {
        return receiverPaymentId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getFee() {
        return fee;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public TransactionCategory getCategory() {
        return category;
    }

    public String getNote() {
        return note;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public String getStatus() {
        return status;
    }
}

