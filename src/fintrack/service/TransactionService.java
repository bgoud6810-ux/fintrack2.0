package fintrack.service;

import fintrack.dao.*;
import fintrack.model.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles atomic digital payments, peer transfers, QR scan payments,
 * receipt generation, and duplicate prevention.
 */
public class TransactionService {

    private final UserDao userDao;
    private final AccountDao accountDao;
    private final TransactionDao transactionDao;
    private final ChatDao chatDao;
    private final SecurityService securityService;
    private final SpendingAlertService spendingAlertService;

    public TransactionService(UserDao userDao, AccountDao accountDao, TransactionDao transactionDao,
                              ChatDao chatDao, SecurityService securityService, SpendingAlertService spendingAlertService) {
        this.userDao = userDao;
        this.accountDao = accountDao;
        this.transactionDao = transactionDao;
        this.chatDao = chatDao;
        this.securityService = securityService;
        this.spendingAlertService = spendingAlertService;
    }

    /**
     * Executes Send Money (P2P or Merchant) with Section 15 Security Token verification.
     */
    public synchronized Receipt sendMoney(String senderUserId, String recipientIdentifier, BigDecimal amount,
                                         TransactionCategory category, String note, String idempotencyKey,
                                         SecurityToken securityToken, String operationType) throws Exception {

        // 1. Enforce Section 15 Service-Level Security Authorization
        if (!securityService.validateAndConsumeToken(securityToken, senderUserId, operationType)) {
            throw new SecurityException("Payment rejected: Invalid, expired, or missing security authorization token.");
        }

        // 2. Prevent Duplicate Transactions (Idempotency)
        if (idempotencyKey != null) {
            Optional<Transaction> existingTx = transactionDao.findByIdempotencyKey(idempotencyKey);
            if (existingTx.isPresent()) {
                Transaction t = existingTx.get();
                return new Receipt(t.getReferenceNumber(), t.getTransactionId(), t.getSenderName(),
                        t.getReceiverName(), senderUserId, recipientIdentifier, t.getAmount(),
                        BigDecimal.ZERO, t.getCategory(), t.getNote(), t.getTimestamp(), "FinTrack Direct", t.getStatus());
            }
        }

        // 3. Validation: Amount
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Payment amount must be greater than zero.");
        }

        // 4. Sender Verification
        User sender = userDao.findById(senderUserId)
                .orElseThrow(() -> new IllegalArgumentException("Sender user not found."));

        Account senderAccount = accountDao.findByUserId(senderUserId)
                .orElseThrow(() -> new IllegalStateException("Sender account not found."));

        // 5. Recipient Resolution
        Optional<User> recipientUserOpt = userDao.findByEmail(recipientIdentifier);
        if (recipientUserOpt.isEmpty()) {
            recipientUserOpt = userDao.findByPaymentId(recipientIdentifier);
        }
        if (recipientUserOpt.isEmpty()) {
            recipientUserOpt = userDao.findByMobileNumber(recipientIdentifier);
        }

        String receiverName;
        String receiverId;
        TransactionType txType;
        TransactionCategory finalCategory = category != null ? category : TransactionCategory.TRANSFER;

        if (recipientUserOpt.isPresent()) {
            User recipient = recipientUserOpt.get();
            if (recipient.getUserId().equals(senderUserId)) {
                throw new IllegalArgumentException("Self-transfers are not permitted via Send Money.");
            }
            receiverName = recipient.getFullName();
            receiverId = recipient.getUserId();
            // If transferred to another registered peer, it's a TRANSFER unless explicit expense
            txType = TransactionType.TRANSFER;
            finalCategory = TransactionCategory.TRANSFER;
        } else {
            // Merchant / external payment ID
            receiverName = recipientIdentifier.contains("@") ? recipientIdentifier.split("@")[0] : recipientIdentifier;
            receiverId = "ext-" + recipientIdentifier;
            txType = TransactionType.EXPENSE; // Consumption expense!
            if (finalCategory == TransactionCategory.TRANSFER || finalCategory == null) {
                finalCategory = TransactionCategory.OTHER;
            }
        }

        // 6. Check Available Balance & Atomic Balance Adjustment
        if (senderAccount.getBalance().compareTo(amount) < 0) {
            throw new IllegalStateException("Insufficient balance. Available: ₹" + senderAccount.getBalance() + ", Required: ₹" + amount);
        }

        // Atomic Deduction
        senderAccount.deduct(amount);
        accountDao.update(senderAccount);

        // Atomic Credit if recipient is registered
        if (recipientUserOpt.isPresent()) {
            Optional<Account> recipientAccountOpt = accountDao.findByUserId(receiverId);
            if (recipientAccountOpt.isPresent()) {
                Account recipientAccount = recipientAccountOpt.get();
                recipientAccount.credit(amount);
                accountDao.update(recipientAccount);
            }
        }

        // 7. Save Transaction Record
        String refNo = "FTX" + System.currentTimeMillis();
        String txId = UUID.randomUUID().toString();
        LocalDateTime txTime = LocalDateTime.now();

        Transaction tx = new Transaction(
                txId, refNo, senderUserId, receiverId,
                sender.getFullName(), receiverName, amount,
                txType, finalCategory, txTime, note, "SUCCESS", idempotencyKey
        );
        tx.setSenderAccountId(senderAccount.getAccountId());
        if (recipientUserOpt.isPresent()) {
            accountDao.findByUserId(receiverId).ifPresent(acc -> tx.setReceiverAccountId(acc.getAccountId()));
        }
        transactionDao.save(tx);

        // Also record corresponding RECEIVED entry for the recipient if internal user in in-memory mode
        // (JDBC mode stores a single row linking sender_account_id and receiver_account_id)
        if (recipientUserOpt.isPresent() && !(transactionDao instanceof fintrack.dao.jdbc.JdbcTransactionDao)) {
            Transaction rxTx = new Transaction(
                    UUID.randomUUID().toString(), refNo, senderUserId, receiverId,
                    sender.getFullName(), receiverName, amount,
                    TransactionType.RECEIVED, finalCategory, txTime, note, "SUCCESS", "rx-" + idempotencyKey
            );
            rxTx.setSenderAccountId(senderAccount.getAccountId());
            accountDao.findByUserId(receiverId).ifPresent(acc -> rxTx.setReceiverAccountId(acc.getAccountId()));
            transactionDao.save(rxTx);
        }

        // 8. Trigger Automatic Spending Limit Alerts for consumption expenses
        if (txType == TransactionType.EXPENSE && spendingAlertService != null) {
            spendingAlertService.evaluateLimits(senderUserId);
        }

        // 9. Generate Digital Receipt
        return new Receipt(
                refNo, txId, sender.getFullName(), receiverName,
                sender.getPaymentId(), recipientIdentifier, amount,
                BigDecimal.ZERO, finalCategory, note, txTime,
                "FinTrack Direct Payment", "SUCCESS"
        );
    }

    /**
     * Settles a pending Chat Payment Request with Section 15 verification.
     */
    public synchronized Receipt settlePaymentRequest(String senderUserId, String messageId, SecurityToken token) throws Exception {
        ChatMessage msg = chatDao.findById(messageId)
                .orElseThrow(() -> new IllegalArgumentException("Chat payment request not found: " + messageId));

        if (!msg.isPaymentRequest() || !"PENDING".equalsIgnoreCase(msg.getRequestStatus())) {
            throw new IllegalStateException("Payment request is already processed or invalid.");
        }

        String requesterId = msg.getSenderUserId();
        User requester = userDao.findById(requesterId)
                .orElseThrow(() -> new IllegalStateException("Requester user not found."));

        String idempotencyKey = "chat-settle-" + messageId;
        Receipt receipt = sendMoney(
                senderUserId, requester.getPaymentId(), msg.getRequestAmount(),
                TransactionCategory.TRANSFER, "Settled request: " + msg.getText(),
                idempotencyKey, token, "PAY_REQUEST"
        );

        // Update Chat Request Status to PAID
        msg.setRequestStatus("PAID");
        msg.setReferenceNumber(receipt.getReferenceNumber());
        chatDao.update(msg);

        return receipt;
    }

    public List<Transaction> getUserTransactions(String userId) {
        return transactionDao.findByUserId(userId);
    }
}

