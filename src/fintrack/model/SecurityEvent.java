package fintrack.model;

import java.time.LocalDateTime;

/**
 * Represents an audit trail security event.
 * Aligned with MySQL fintrack_new.security_events schema.
 */
public class SecurityEvent {

    /**
     * Exact enum values permitted by MySQL security_events.verification_status ENUM.
     */
    public enum VerificationStatus {
        SUCCESS,
        FAILED,
        CANCELLED,
        LOCKED
    }

    private final String eventId;
    private final String userId;        // BIGINT NOT NULL
    private String sessionId;           // BIGINT NULL
    private String transactionId;       // BIGINT NULL
    private final String actionType;    // VARCHAR(100) NOT NULL
    private final String verificationStatus; // ENUM('SUCCESS','FAILED','CANCELLED','LOCKED') NOT NULL
    private String reasonCode;          // VARCHAR(100) NULL
    private String eventDetails;        // JSON NULL (represented as JSON string)
    private LocalDateTime eventTime;    // TIMESTAMP DEFAULT CURRENT_TIMESTAMP

    public SecurityEvent(String eventId, String userId, String sessionId, String transactionId,
                         String actionType, String verificationStatus, String reasonCode,
                         String eventDetails, LocalDateTime eventTime) {
        this.eventId = eventId;
        this.userId = userId;
        this.sessionId = sessionId;
        this.transactionId = transactionId;
        this.actionType = actionType;
        this.verificationStatus = verificationStatus;
        this.reasonCode = reasonCode;
        this.eventDetails = eventDetails;
        this.eventTime = eventTime != null ? eventTime : LocalDateTime.now();
    }

    public SecurityEvent(String userId, String actionType, String verificationStatus, String reasonCode, String eventDetails) {
        this(null, userId, null, null, actionType, verificationStatus, reasonCode, eventDetails, LocalDateTime.now());
    }

    public SecurityEvent(String userId, String sessionId, String transactionId,
                         String actionType, VerificationStatus status, String reasonCode,
                         String eventDetails) {
        this(null, userId, sessionId, transactionId, actionType,
             status != null ? status.name() : null, reasonCode, eventDetails, LocalDateTime.now());
    }

    public static boolean isValidVerificationStatus(String status) {
        if (status == null) return false;
        for (VerificationStatus vs : VerificationStatus.values()) {
            if (vs.name().equals(status)) return true;
        }
        return false;
    }

    public String getEventId() {
        return eventId;
    }

    public String getUserId() {
        return userId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public String getActionType() {
        return actionType;
    }

    public String getVerificationStatus() {
        return verificationStatus;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public void setReasonCode(String reasonCode) {
        this.reasonCode = reasonCode;
    }

    public String getEventDetails() {
        return eventDetails;
    }

    public void setEventDetails(String eventDetails) {
        this.eventDetails = eventDetails;
    }

    public LocalDateTime getEventTime() {
        return eventTime;
    }

    public void setEventTime(LocalDateTime eventTime) {
        this.eventTime = eventTime;
    }
}
