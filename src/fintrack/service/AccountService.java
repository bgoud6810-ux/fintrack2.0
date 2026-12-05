package fintrack.service;

import fintrack.dao.AccountDao;
import fintrack.dao.TransactionDao;
import fintrack.model.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages user accounts, balance security masking, and deposits.
 */
public class AccountService {

    private final AccountDao accountDao;
    private final TransactionDao transactionDao;
    private final SecurityService securityService;

    public AccountService(AccountDao accountDao, TransactionDao transactionDao, SecurityService securityService) {
        this.accountDao = accountDao;
        this.transactionDao = transactionDao;
        this.securityService = securityService;
    }

    /**
     * Default masked balance representation.
     */
    public String getMaskedBalance(String userId) {
        return "₹ ••••••••";
    }

    /**
     * Retrieves the unmasked numeric balance only after valid security token authorization.
     */
    public BigDecimal getUnmaskedBalanceWithToken(String userId, SecurityToken token) throws SecurityException {
        if (!securityService.validateAndConsumeToken(token, userId, "UNMASK_BALANCE")) {
            throw new SecurityException("Unauthorized access to account balance. Security verification required.");
        }

        return getDirectBalance(userId);
    }

    /**
     * Internal method for system/service calculations.
     */
    public BigDecimal getDirectBalance(String userId) {
        return accountDao.findByUserId(userId)
                .map(Account::getBalance)
                .orElse(BigDecimal.ZERO);
    }

    public Optional<Account> getAccount(String userId) {
        return accountDao.findByUserId(userId);
    }

    /**
     * Simulated wallet deposit/top-up.
     */
    public synchronized Receipt depositFunds(String userId, BigDecimal amount, String sourceBank) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Deposit amount must be positive.");
        }

        Account account = accountDao.findByUserId(userId)
                .orElseThrow(() -> new IllegalStateException("Account not found for user: " + userId));

        account.credit(amount);
        accountDao.update(account);

        String refNo = "FTD" + System.currentTimeMillis();
        String txId = UUID.randomUUID().toString();

        Transaction tx = new Transaction(
                txId, refNo, "bank-external", userId,
                sourceBank != null ? sourceBank : "Bank Transfer", "Wallet",
                amount, TransactionType.DEPOSIT, TransactionCategory.DEPOSIT,
                LocalDateTime.now(), "Wallet Top-up from " + sourceBank, "SUCCESS", "dep-" + refNo
        );
        transactionDao.save(tx);

        return new Receipt(
                refNo, txId, sourceBank, "FinTrack Wallet",
                sourceBank, "wallet@" + userId,
                amount, BigDecimal.ZERO, TransactionCategory.DEPOSIT,
                "Wallet Top-up", LocalDateTime.now(), "Net Banking / UPI", "SUCCESS"
        );
    }
}

