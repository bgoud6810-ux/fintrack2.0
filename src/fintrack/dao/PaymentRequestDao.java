package fintrack.dao;

import fintrack.model.PaymentRequest;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object interface for PaymentRequest entities.
 * Aligned with MySQL fintrack_new.payment_requests schema.
 */
public interface PaymentRequestDao {
    void save(PaymentRequest request);
    Optional<PaymentRequest> findById(String requestId);
    List<PaymentRequest> findByRequesterAccountId(String requesterAccountId);
    List<PaymentRequest> findByPayerAccountId(String payerAccountId);
    List<PaymentRequest> findByAccountId(String accountId);
    void update(PaymentRequest request);
}

