package fintrack.dao;

import fintrack.model.SpendingAlert;
import fintrack.model.SpendingLimit;
import fintrack.model.SpendingLimitType;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object interface for SpendingLimit entities.
 * Aligned with MySQL fintrack_new.spending_limits schema.
 */
public interface SpendingLimitDao {
    Optional<SpendingLimit> findById(String limitId);
    List<SpendingLimit> findByAccountId(String accountId);
    Optional<SpendingLimit> findByAccountIdAndType(String accountId, SpendingLimitType type);

    // Backward-compatible user-scoped methods
    List<SpendingLimit> findByUserId(String userId);
    Optional<SpendingLimit> findByUserIdAndType(String userId, SpendingLimitType type);
    void save(SpendingLimit limit);
    void update(SpendingLimit limit);
    default boolean deleteByAccountIdAndType(String accountId, SpendingLimitType type) {
        return false;
    }

    void saveAlert(SpendingAlert alert);
    List<SpendingAlert> findAlertsByUserId(String userId);
    boolean hasAlertBeenIssued(String userId, SpendingLimitType type, int thresholdPercent, String periodIdentifier);
}
