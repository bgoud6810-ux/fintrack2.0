package fintrack.model;

import java.time.LocalDateTime;

/**
 * Represents an active or historical user session.
 * Aligned with MySQL fintrack_new.auth_sessions schema.
 */
public class AuthSession {
    private final String sessionId;
    private final String userId;              // BIGINT NOT NULL
    private final String sessionTokenHash;    // CHAR(64) NOT NULL UNIQUE (SHA-256 hex string)
    private String deviceLabel;               // VARCHAR(100) NULL
    private LocalDateTime createdAt;          // TIMESTAMP DEFAULT CURRENT_TIMESTAMP
    private LocalDateTime lastActivity;       // TIMESTAMP NULL
    private LocalDateTime expiresAt;          // TIMESTAMP NOT NULL
    private LocalDateTime revokedAt;          // TIMESTAMP NULL

    public AuthSession(String sessionId, String userId, String sessionTokenHash, String deviceLabel,
                       LocalDateTime createdAt, LocalDateTime lastActivity, LocalDateTime expiresAt, LocalDateTime revokedAt) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.sessionTokenHash = sessionTokenHash;
        this.deviceLabel = deviceLabel;
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
        this.lastActivity = lastActivity;
        this.expiresAt = expiresAt;
        this.revokedAt = revokedAt;
    }

    public AuthSession(String userId, String sessionTokenHash, String deviceLabel, LocalDateTime expiresAt) {
        this(null, userId, sessionTokenHash, deviceLabel, LocalDateTime.now(), LocalDateTime.now(), expiresAt, null);
    }

    public static boolean isValidTokenHash(String tokenHash) {
        return tokenHash != null && tokenHash.length() == 64 && tokenHash.matches("^[0-9a-fA-F]{64}$");
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getUserId() {
        return userId;
    }

    public String getSessionTokenHash() {
        return sessionTokenHash;
    }

    public String getDeviceLabel() {
        return deviceLabel;
    }

    public void setDeviceLabel(String deviceLabel) {
        this.deviceLabel = deviceLabel;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getLastActivity() {
        return lastActivity;
    }

    public void setLastActivity(LocalDateTime lastActivity) {
        this.lastActivity = lastActivity;
    }

    public void touch() {
        this.lastActivity = LocalDateTime.now();
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(LocalDateTime revokedAt) {
        this.revokedAt = revokedAt;
    }

    public void revoke() {
        this.revokedAt = LocalDateTime.now();
    }

    public boolean isValid() {
        return revokedAt == null && expiresAt != null && LocalDateTime.now().isBefore(expiresAt);
    }
}
