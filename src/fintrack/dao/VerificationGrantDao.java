package fintrack.dao;

import fintrack.model.VerificationGrant;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * Data Access Object interface for VerificationGrant entities.
 * Aligned with MySQL fintrack_new.verification_grants schema.
 */
public interface VerificationGrantDao {
    void save(VerificationGrant grant);
    Optional<VerificationGrant> findById(String grantId);
    Optional<VerificationGrant> findByTokenHash(String tokenHash);
    void markConsumed(String grantId);

    /**
     * Atomically consumes a verification grant validating user_id, session_id, action_type,
     * operation context (recipientAccountId, paymentRequestId, amount, resourceReference),
     * unconsumed status (consumed_at IS NULL), and expiration (expires_at > CURRENT_TIMESTAMP).
     *
     * @return true if exactly one row was updated (grant consumed successfully); false otherwise.
     */
    boolean consumeGrant(String grantId, String userId, String sessionId, String actionType,
                         String recipientAccountId, String paymentRequestId,
                         BigDecimal amount, String resourceReference);

    default boolean consumeGrant(VerificationGrant grant) {
        if (grant == null) return false;
        return consumeGrant(grant.getGrantId(), grant.getUserId(), grant.getSessionId(), grant.getActionType(),
                grant.getRecipientAccountId(), grant.getPaymentRequestId(), grant.getAmount(), grant.getResourceReference());
    }
}
