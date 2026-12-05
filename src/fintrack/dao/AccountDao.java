package fintrack.dao;

import fintrack.model.Account;
import java.util.Optional;

/**
 * Data Access Object interface for Account entities.
 * Aligned with MySQL fintrack_new.accounts schema.
 */
public interface AccountDao {
    Optional<Account> findByUserId(String userId);

    Optional<Account> findByAccountId(String accountId);

    Optional<Account> findByAccountNumber(String accountNumber);

    void save(Account account);

    void update(Account account);
}
