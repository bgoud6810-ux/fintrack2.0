package fintrack.dao;

import fintrack.model.Transaction;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object interface for Transaction entities.
 * Aligned with MySQL fintrack_new.transactions schema.
 */
public interface TransactionDao {
    void save(Transaction transaction);
    Optional<Transaction> findById(String transactionId);
    Optional<Transaction> findByReferenceNumber(String referenceNumber);
    Optional<Transaction> findByIdempotencyKey(String key);
    List<Transaction> findByUserId(String userId);
    List<Transaction> findByAccountId(String accountId);
    List<Transaction> findBySenderAccountId(String senderAccountId);
    List<Transaction> findByReceiverAccountId(String receiverAccountId);
    List<Transaction> findAll();
}
