package fintrack.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a chat message or payment request between users.
 */
public class ChatMessage {
    private final String messageId;
    private final String senderUserId;
    private final String receiverUserId;
    private final String text;
    private final LocalDateTime timestamp;
    private final boolean isPaymentRequest;
    private final BigDecimal requestAmount;
    private String requestStatus; // PENDING, PAID, CANCELLED
    private String referenceNumber;

    public ChatMessage(String messageId, String senderUserId, String receiverUserId, String text,
                       LocalDateTime timestamp, boolean isPaymentRequest, BigDecimal requestAmount,
                       String requestStatus, String referenceNumber) {
        this.messageId = messageId;
        this.senderUserId = senderUserId;
        this.receiverUserId = receiverUserId;
        this.text = text;
        this.timestamp = timestamp != null ? timestamp : LocalDateTime.now();
        this.isPaymentRequest = isPaymentRequest;
        this.requestAmount = requestAmount;
        this.requestStatus = requestStatus != null ? requestStatus : "PENDING";
        this.referenceNumber = referenceNumber;
    }

    public String getMessageId() {
        return messageId;
    }

    public String getSenderUserId() {
        return senderUserId;
    }

    public String getReceiverUserId() {
        return receiverUserId;
    }

    public String getText() {
        return text;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public boolean isPaymentRequest() {
        return isPaymentRequest;
    }

    public BigDecimal getRequestAmount() {
        return requestAmount;
    }

    public String getRequestStatus() {
        return requestStatus;
    }

    public void setRequestStatus(String requestStatus) {
        this.requestStatus = requestStatus;
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public void setReferenceNumber(String referenceNumber) {
        this.referenceNumber = referenceNumber;
    }
}

