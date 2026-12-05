package fintrack.model;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;

/**
 * Represents a registered user in FinTrack.
 * Aligned with MySQL fintrack_new.users schema.
 */
public class User {
    private final String userId;
    private String fullName;
    private String email;
    private String mobileNumber; // mapped to phone VARCHAR(15) NULL
    private String paymentId;    // retained for UI handle display & backward compatibility
    private String passwordHash;
    private byte[] passwordSalt; // VARBINARY(32)
    private String passwordAlgorithm; // VARCHAR(50)
    private int passwordIterations;   // INT
    private String accountStatus;     // ENUM('ACTIVE','BLOCKED','INACTIVE')
    private LocalDateTime passwordChangedAt; // DATETIME NULL
    private LocalDateTime createdAt;  // TIMESTAMP DEFAULT CURRENT_TIMESTAMP

    // Security state fields (persisted to security_state table in Phase 2)
    private int failedAttempts;
    private LocalDateTime lockedUntil;

    /**
     * Backward-compatible constructor for existing UI and in-memory flows.
     */
    public User(String userId, String fullName, String mobileNumber, String paymentId, String passwordHash, String salt) {
        this.userId = userId;
        this.fullName = fullName;
        this.mobileNumber = mobileNumber;
        this.paymentId = paymentId;
        this.passwordHash = passwordHash;
        this.passwordSalt = salt != null ? salt.getBytes(StandardCharsets.UTF_8) : new byte[0];
        this.email = (paymentId != null && paymentId.contains("@")) ? paymentId : (userId + "@fintrack.com");
        this.passwordAlgorithm = "SHA-256";
        this.passwordIterations = 1;
        this.accountStatus = "ACTIVE";
        this.passwordChangedAt = null;
        this.createdAt = LocalDateTime.now();
        this.failedAttempts = 0;
        this.lockedUntil = null;
    }

    /**
     * Full schema constructor aligned with fintrack_new.users.
     */
    public User(String userId, String fullName, String email, String phone, String paymentId,
                String passwordHash, byte[] passwordSalt, String passwordAlgorithm,
                int passwordIterations, String accountStatus,
                LocalDateTime passwordChangedAt, LocalDateTime createdAt) {
        this.userId = userId;
        this.fullName = fullName;
        this.email = email;
        this.mobileNumber = phone;
        this.paymentId = paymentId;
        this.passwordHash = passwordHash;
        this.passwordSalt = passwordSalt != null ? passwordSalt.clone() : new byte[0];
        this.passwordAlgorithm = passwordAlgorithm != null ? passwordAlgorithm : "SHA-256";
        this.passwordIterations = passwordIterations > 0 ? passwordIterations : 1;
        this.accountStatus = accountStatus != null ? accountStatus : "ACTIVE";
        this.passwordChangedAt = passwordChangedAt;
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
        this.failedAttempts = 0;
        this.lockedUntil = null;
    }

    public String getUserId() {
        return userId;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getMobileNumber() {
        return mobileNumber;
    }

    public void setMobileNumber(String mobileNumber) {
        this.mobileNumber = mobileNumber;
    }

    public String getPhone() {
        return mobileNumber;
    }

    public void setPhone(String phone) {
        this.mobileNumber = phone;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(String paymentId) {
        this.paymentId = paymentId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public byte[] getPasswordSalt() {
        return passwordSalt != null ? passwordSalt.clone() : new byte[0];
    }

    public void setPasswordSalt(byte[] passwordSalt) {
        this.passwordSalt = passwordSalt != null ? passwordSalt.clone() : new byte[0];
    }

    /**
     * Backward-compatible string salt getter (returns UTF-8 or Base64 string).
     */
    public String getSalt() {
        if (passwordSalt == null || passwordSalt.length == 0) return "";
        return new String(passwordSalt, StandardCharsets.UTF_8);
    }

    /**
     * Backward-compatible string salt setter.
     */
    public void setSalt(String salt) {
        this.passwordSalt = salt != null ? salt.getBytes(StandardCharsets.UTF_8) : new byte[0];
    }

    public String getPasswordAlgorithm() {
        return passwordAlgorithm;
    }

    public void setPasswordAlgorithm(String passwordAlgorithm) {
        this.passwordAlgorithm = passwordAlgorithm;
    }

    public int getPasswordIterations() {
        return passwordIterations;
    }

    public void setPasswordIterations(int passwordIterations) {
        this.passwordIterations = passwordIterations;
    }

    public String getAccountStatus() {
        return accountStatus;
    }

    public void setAccountStatus(String accountStatus) {
        this.accountStatus = accountStatus;
    }

    public LocalDateTime getPasswordChangedAt() {
        return passwordChangedAt;
    }

    public void setPasswordChangedAt(LocalDateTime passwordChangedAt) {
        this.passwordChangedAt = passwordChangedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public void setFailedAttempts(int failedAttempts) {
        this.failedAttempts = failedAttempts;
    }

    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }

    public void setLockedUntil(LocalDateTime lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

    public boolean isLocked() {
        return lockedUntil != null && LocalDateTime.now().isBefore(lockedUntil);
    }
}
