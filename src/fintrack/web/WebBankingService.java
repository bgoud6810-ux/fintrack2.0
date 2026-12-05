package fintrack.web;

import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcBudgetDao;
import fintrack.dao.jdbc.JdbcChatDao;
import fintrack.dao.jdbc.JdbcContactDao;
import fintrack.dao.jdbc.JdbcPaymentRequestDao;
import fintrack.dao.jdbc.JdbcSecurityEventDao;
import fintrack.dao.jdbc.JdbcSecurityStateDao;
import fintrack.dao.jdbc.JdbcSpendingLimitDao;
import fintrack.dao.jdbc.JdbcTransactionDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.model.Account;
import fintrack.model.Budget;
import fintrack.model.ChatMessage;
import fintrack.model.Contact;
import fintrack.model.PaymentRequest;
import fintrack.model.SecurityEvent;
import fintrack.model.SecurityState;
import fintrack.model.SpendingAlert;
import fintrack.model.SpendingLimit;
import fintrack.model.SpendingLimitType;
import fintrack.model.Transaction;
import fintrack.model.TransactionCategory;
import fintrack.model.TransactionType;
import fintrack.model.User;
import fintrack.service.AuthService;
import fintrack.service.AuthService.LoginResult;
import fintrack.service.RegistrationService;
import fintrack.util.DatabaseConnection;
import fintrack.util.DbErrorInfo;
import fintrack.util.PasswordSecurityUtil;
import fintrack.util.SchemaEnsurer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Web banking service backed by the existing MySQL schema and PBKDF2 auth.
 *
 * <p>All money movement happens in one JDBC transaction using
 * {@code SELECT ... FOR UPDATE}, so balances and ledger rows cannot diverge.
 * Reads reuse the existing JDBC DAOs.</p>
 */
public final class WebBankingService {

    public record LoginOutcome(User user, Account account) {
    }

    private record Recipient(long accountId, long userId, String accountNumber, String fullName) {
    }

    private record AccountRow(long accountId, long userId, String accountNumber, BigDecimal balance, String currency) {
    }

    // ------------------------------------------------------------------
    // Registration and authentication
    // ------------------------------------------------------------------

    public Map<String, Object> register(String fullName, String email, String phone, String password) {
        return dbCall(() -> registerInternal(fullName, email, phone, password));
    }

    private Map<String, Object> registerInternal(String fullName, String email, String phone, String password) {
        RegistrationService service = new RegistrationService();
        RegistrationService.Result result = service.register(fullName, email, phone, password);
        if (!result.success) {
            String message = result.message == null ? "Registration failed." : result.message;
            int status = result.databaseError ? 503
                    : message.toLowerCase(Locale.ROOT).contains("already exists") ? 409
                    : 400;
            throw new ApiException(status, message);
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("message", result.message);
        response.put("userId", result.userId);
        response.put("accountNumber", result.accountNumber);
        return response;
    }

    public LoginOutcome login(String email, String password) {
        return dbCall(() -> loginInternal(email, password));
    }

    private LoginOutcome loginInternal(String email, String password) {
        JdbcUserDao userDao = new JdbcUserDao();
        JdbcAccountDao accountDao = new JdbcAccountDao();
        JdbcSecurityStateDao security = new JdbcSecurityStateDao();

        Optional<User> userOpt = userDao.findByEmail(email);
        if (userOpt.isEmpty()) {
            // Do not reveal whether an email exists.
            throw new ApiException(401, "Invalid email or password.");
        }
        User user = userOpt.get();

        Optional<SecurityState> state = security.findByUserId(user.getUserId());
        if (state.isPresent() && state.get().isLocked()) {
            long seconds = Math.max(1, Duration.between(LocalDateTime.now(), state.get().getLockedUntil()).getSeconds());
            throw new ApiException(423, "Account is temporarily locked. Try again in " + seconds + " seconds.");
        }

        AuthService auth = new AuthService(userDao, accountDao);
        LoginResult result = auth.authenticate(email, password);

        if (result.isSuccess()) {
            security.resetFailedAttempts(user.getUserId());
            recordSecurityEvent(user.getUserId(), null, null, "LOGIN_AUTHENTICATION",
                    SecurityEvent.VerificationStatus.SUCCESS, "WEB_LOGIN_SUCCESS", null);
            Account account = accountDao.findByUserId(user.getUserId())
                    .orElseThrow(() -> new ApiException(500, "Your account is not provisioned. Contact support."));
            return new LoginOutcome(result.getUser(), account);
        }

        String message = result.getMessage() == null ? "" : result.getMessage().toLowerCase(Locale.ROOT);
        if (message.contains("blocked") || message.contains("inactive") || message.contains("not active")) {
            recordSecurityEvent(user.getUserId(), null, null, "LOGIN_AUTHENTICATION",
                    SecurityEvent.VerificationStatus.FAILED, "ACCOUNT_INACTIVE_OR_BLOCKED", null);
            throw new ApiException(403, result.getMessage());
        }

        security.recordFailedAttempt(user.getUserId());
        Optional<SecurityState> after = security.findByUserId(user.getUserId());
        if (after.isPresent() && after.get().isLocked()) {
            recordSecurityEvent(user.getUserId(), null, null, "LOGIN_AUTHENTICATION",
                    SecurityEvent.VerificationStatus.LOCKED, "MAX_FAILED_ATTEMPTS", null);
            throw new ApiException(423, "Too many failed attempts. Account locked for 5 minutes.");
        }
        recordSecurityEvent(user.getUserId(), null, null, "LOGIN_AUTHENTICATION",
                SecurityEvent.VerificationStatus.FAILED, "INVALID_PASSWORD", null);
        throw new ApiException(401, "Invalid email or password.");
    }

    public Map<String, Object> me(String userId) {
        return dbCall(() -> meInternal(userId));
    }

    private Map<String, Object> meInternal(String userId) {
        User user = requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId).orElse(null);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("user", userMap(user));
        response.put("account", account == null ? null : accountMap(account, user.getAccountStatus()));
        return response;
    }

    public Map<String, Object> account(String userId) {
        return dbCall(() -> accountInternal(userId));
    }

    private Map<String, Object> accountInternal(String userId) {
        User user = requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("account", accountMap(account, user.getAccountStatus()));
        return response;
    }

    public Map<String, Object> updateProfile(String userId, String fullName, String phone, boolean phoneProvided) {
        return dbCall(() -> updateProfileInternal(userId, fullName, phone, phoneProvided));
    }

    private Map<String, Object> updateProfileInternal(String userId, String fullName, String phone, boolean phoneProvided) {
        User user = requireUser(userId);
        if (fullName != null) {
            String trimmed = fullName.trim();
            if (trimmed.length() < 2 || trimmed.length() > 100) {
                throw new ApiException(400, "Full name must be between 2 and 100 characters.");
            }
            user.setFullName(trimmed);
        }
        if (phoneProvided) {
            String trimmed = phone == null ? "" : phone.trim();
            if (trimmed.isEmpty()) {
                user.setPhone(null);
            } else {
                String digits = trimmed.replaceAll("[^0-9]", "");
                if (!digits.matches("[0-9]{7,15}")) {
                    throw new ApiException(400, "Phone number must contain 7 to 15 digits.");
                }
                ensurePhoneAvailable(Long.parseLong(userId), digits);
                user.setPhone(digits);
            }
        }
        new JdbcUserDao().update(user);
        return me(userId);
    }

    private void ensurePhoneAvailable(long currentUserId, String digits) {
        String sql = "SELECT user_id FROM users WHERE phone = ? AND user_id <> ? LIMIT 1";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, digits);
            ps.setLong(2, currentUserId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    throw new ApiException(409, "An account with this phone number already exists.");
                }
            }
        } catch (ApiException e) {
            throw e;
        } catch (SQLException e) {
            throw databaseError(e);
        }
    }

    public void changePassword(String userId, String currentPassword, String newPassword) {
        dbRun(() -> changePasswordInternal(userId, currentPassword, newPassword));
    }

    private void changePasswordInternal(String userId, String currentPassword, String newPassword) {
        User user = requireUser(userId);
        confirmPassword(user, currentPassword);
        if (newPassword == null || newPassword.length() < 8) {
            throw new ApiException(400, "New password must be at least 8 characters long.");
        }
        if (newPassword.length() > 128) {
            throw new ApiException(400, "New password is too long.");
        }
        try {
            byte[] salt = PasswordSecurityUtil.generateSalt();
            String hash = PasswordSecurityUtil.hashPbkdf2Default(newPassword.toCharArray(), salt);
            user.setPasswordSalt(salt);
            user.setPasswordHash(hash);
            user.setPasswordAlgorithm(PasswordSecurityUtil.ALGORITHM_PBKDF2);
            user.setPasswordIterations(PasswordSecurityUtil.DEFAULT_PBKDF2_ITERATIONS);
            user.setPasswordChangedAt(LocalDateTime.now());
            new JdbcUserDao().update(user);
            recordSecurityEvent(userId, null, null, "PASSWORD_CHANGE",
                    SecurityEvent.VerificationStatus.SUCCESS, "WEB_PASSWORD_UPDATED", null);
        } catch (SecurityException e) {
            throw new ApiException(500, "Password could not be updated securely. Please try again.");
        }
    }

    // ------------------------------------------------------------------
    // Banking operations
    // ------------------------------------------------------------------

    public Map<String, Object> deposit(String userId, BigDecimal amount, String method, String clientIdempotencyKey) {
        requireUser(userId);
        String source = normalizeMethod(method, "UPI");
        String description = "Add money via " + source;
        String idempotencyKey = normalizeIdempotencyKey(clientIdempotencyKey, "web-dep-");

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Optional<Long> existing = findTransactionId(conn, idempotencyKey);
                if (existing.isPresent()) {
                    conn.commit();
                    return existingReceipt(conn, existing.get(), Long.parseLong(userId));
                }
                AccountRow account = lockAccountByUser(conn, Long.parseLong(userId));
                BigDecimal newBalance = account.balance().add(amount);
                updateBalance(conn, account.accountId(), newBalance);
                long txId = insertTransaction(conn, null, account.accountId(), "DEPOSIT", amount,
                        "SUCCESS", idempotencyKey, description);
                conn.commit();
                return receipt(txId, amount, newBalance, "DEPOSIT", description, account.currency());
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    public Map<String, Object> withdraw(String userId, BigDecimal amount, String method, String password) {
        User user = requireUser(userId);
        confirmPassword(user, password);
        String source = normalizeMethod(method, "ATM");
        String description = "Withdrawal via " + source;
        String idempotencyKey = "web-wd-" + UUID.randomUUID();

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                AccountRow account = lockAccountByUser(conn, Long.parseLong(userId));
                if (account.balance().compareTo(amount) < 0) {
                    throw new ApiException(422, "Insufficient balance. Available: " + money(account.balance()) + ".");
                }
                BigDecimal newBalance = account.balance().subtract(amount);
                updateBalance(conn, account.accountId(), newBalance);
                long txId = insertTransaction(conn, account.accountId(), null, "WITHDRAWAL", amount,
                        "SUCCESS", idempotencyKey, description);
                conn.commit();
                recordSecurityEvent(userId, null, String.valueOf(txId), "WITHDRAWAL_AUTHORIZATION",
                        SecurityEvent.VerificationStatus.SUCCESS, "WEB_WITHDRAWAL_COMPLETE", null);
                evaluateAndPersistAlerts(userId, String.valueOf(account.accountId()));
                return receipt(txId, amount, newBalance, "WITHDRAWAL", description, account.currency());
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    public Map<String, Object> transfer(String userId, String recipientIdentifier, BigDecimal amount,
                                        String note, String password, String clientIdempotencyKey) {
        User user = requireUser(userId);
        confirmPassword(user, password);
        if (recipientIdentifier == null || recipientIdentifier.isBlank()) {
            throw new ApiException(400, "Recipient account number, email or phone is required.");
        }
        String idempotencyKey = normalizeIdempotencyKey(clientIdempotencyKey, "web-trf-");
        String description = (note == null || note.isBlank()) ? "Peer transfer" : note.trim();
        if (description.length() > 255) {
            description = description.substring(0, 255);
        }

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Optional<Long> existing = findTransactionId(conn, idempotencyKey);
                if (existing.isPresent()) {
                    conn.commit();
                    return existingReceipt(conn, existing.get(), Long.parseLong(userId));
                }

                Recipient recipient = resolveRecipient(conn, recipientIdentifier);
                if (recipient.userId() == Long.parseLong(userId)) {
                    throw new ApiException(400, "You cannot transfer money to your own account.");
                }

                AccountRow sender = lockAccountByUser(conn, Long.parseLong(userId));
                AccountRow receiver = lockAccountById(conn, recipient.accountId(), sender.accountId());

                if (sender.balance().compareTo(amount) < 0) {
                    throw new ApiException(422, "Insufficient balance. Available: " + money(sender.balance()) + ".");
                }

                BigDecimal senderBalance = sender.balance().subtract(amount);
                BigDecimal receiverBalance = receiver.balance().add(amount);
                updateBalance(conn, sender.accountId(), senderBalance);
                updateBalance(conn, receiver.accountId(), receiverBalance);

                long txId = insertTransaction(conn, sender.accountId(), receiver.accountId(), "TRANSFER",
                        amount, "SUCCESS", idempotencyKey, description);
                conn.commit();

                recordSecurityEvent(userId, null, String.valueOf(txId), "TRANSFER_AUTHORIZATION",
                        SecurityEvent.VerificationStatus.SUCCESS, "WEB_TRANSFER_COMPLETE", null);
                evaluateAndPersistAlerts(userId, String.valueOf(sender.accountId()));

                Map<String, Object> response = receipt(txId, amount, senderBalance, "TRANSFER",
                        description, sender.currency());
                response.put("recipientName", recipient.fullName());
                response.put("recipientAccountNumber", recipient.accountNumber());
                return response;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    public List<Map<String, Object>> transactions(String userId) {
        return dbCall(() -> transactionsInternal(userId));
    }

    private List<Map<String, Object>> transactionsInternal(String userId) {
        User user = requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));
        List<Transaction> list = new JdbcTransactionDao().findByUserId(userId);
        Map<String, String> acctNumMap = accountNumberMap();
        List<Map<String, Object>> result = new ArrayList<>(list.size());
        for (Transaction tx : list) {
            result.add(transactionMap(tx, account.getAccountId(), acctNumMap));
        }
        return result;
    }

    public Map<String, Object> transaction(String userId, String transactionId) {
        return dbCall(() -> transactionInternal(userId, transactionId));
    }

    private Map<String, Object> transactionInternal(String userId, String transactionId) {
        long parsedId = WebUtil.positiveId(transactionId, "transaction ID");
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));
        Transaction tx = new JdbcTransactionDao().findById(String.valueOf(parsedId))
                .orElseThrow(() -> new ApiException(404, "Transaction not found."));
        boolean owned = account.getAccountId().equals(tx.getSenderAccountId())
                || account.getAccountId().equals(tx.getReceiverAccountId());
        if (!owned) {
            throw new ApiException(404, "Transaction not found.");
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("transaction", transactionMap(tx, account.getAccountId(), accountNumberMap()));
        return response;
    }

    // ------------------------------------------------------------------
    // Payment requests
    // ------------------------------------------------------------------

    public List<Map<String, Object>> paymentRequests(String userId) {
        User user = requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));
        String sql = "SELECT pr.request_id, pr.requester_account_id, pr.payer_account_id, pr.amount, " +
                "       pr.status, pr.expires_at, pr.settled_transaction_id, pr.created_at, " +
                "       ra.account_number AS requester_account_number, ru.full_name AS requester_name, " +
                "       pa.account_number AS payer_account_number, pu.full_name AS payer_name " +
                "FROM payment_requests pr " +
                "JOIN accounts ra ON pr.requester_account_id = ra.account_id " +
                "JOIN users ru ON ra.user_id = ru.user_id " +
                "JOIN accounts pa ON pr.payer_account_id = pa.account_id " +
                "JOIN users pu ON pa.user_id = pu.user_id " +
                "WHERE pr.requester_account_id = ? OR pr.payer_account_id = ? " +
                "ORDER BY pr.created_at DESC, pr.request_id DESC";

        List<Map<String, Object>> result = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, Long.parseLong(account.getAccountId()));
            ps.setLong(2, Long.parseLong(account.getAccountId()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(paymentRequestMapping(rs, account.getAccountId()));
                }
            }
        } catch (Exception e) {
            throw databaseError(e);
        }
        return result;
    }

    public Map<String, Object> createPaymentRequest(String userId, String payerIdentifier, BigDecimal amount) {
        requireUser(userId);
        if (payerIdentifier == null || payerIdentifier.isBlank()) {
            throw new ApiException(400, "Payer account number, email or phone is required.");
        }
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                AccountRow requester = lockAccountByUser(conn, Long.parseLong(userId));
                Recipient payer = resolveRecipient(conn, payerIdentifier);
                if (payer.accountId() == requester.accountId()) {
                    throw new ApiException(400, "You cannot request money from your own account.");
                }
                LocalDateTime expiresAt = LocalDateTime.now().plusDays(7);
                String sql = "INSERT INTO payment_requests (requester_account_id, payer_account_id, amount, status, expires_at, created_at) " +
                        "VALUES (?, ?, ?, 'PENDING', ?, NOW())";
                long requestId;
                try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, requester.accountId());
                    ps.setLong(2, payer.accountId());
                    ps.setBigDecimal(3, amount);
                    ps.setTimestamp(4, Timestamp.valueOf(expiresAt));
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        requestId = keys.getLong(1);
                    }
                }
                conn.commit();
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("ok", true);
                response.put("requestId", String.valueOf(requestId));
                response.put("amount", amount);
                response.put("status", "PENDING");
                response.put("expiresAt", expiresAt.toString());
                response.put("payerName", payer.fullName());
                response.put("payerAccountNumber", payer.accountNumber());
                return response;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    public Map<String, Object> acceptPaymentRequest(String userId, String requestId, String password,
                                                    String clientIdempotencyKey) {
        User user = requireUser(userId);
        confirmPassword(user, password);
        String idempotencyKey = normalizeIdempotencyKey(clientIdempotencyKey, "web-pr-");

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                long reqId = WebUtil.positiveId(requestId, "request ID");
                long payerAccountId;
                long requesterAccountId;
                BigDecimal amount;
                String status;
                LocalDateTime expiresAt;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT requester_account_id, payer_account_id, amount, status, expires_at " +
                                "FROM payment_requests WHERE request_id = ? FOR UPDATE")) {
                    ps.setLong(1, reqId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ApiException(404, "Payment request not found.");
                        }
                        requesterAccountId = rs.getLong("requester_account_id");
                        payerAccountId = rs.getLong("payer_account_id");
                        amount = rs.getBigDecimal("amount");
                        status = rs.getString("status");
                        expiresAt = rs.getTimestamp("expires_at").toLocalDateTime();
                    }
                }

                AccountRow payer = lockAccountByUser(conn, Long.parseLong(userId));
                if (payer.accountId() != payerAccountId) {
                    throw new ApiException(403, "Only the intended payer can accept this request.");
                }
                if (!"PENDING".equalsIgnoreCase(status)) {
                    throw new ApiException(409, "This payment request is no longer pending.");
                }
                if (LocalDateTime.now().isAfter(expiresAt)) {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE payment_requests SET status = 'EXPIRED' WHERE request_id = ?")) {
                        ps.setLong(1, reqId);
                        ps.executeUpdate();
                    }
                    conn.commit();
                    throw new ApiException(409, "This payment request has expired.");
                }

                AccountRow requester = lockAccountById(conn, requesterAccountId, payer.accountId());
                if (payer.balance().compareTo(amount) < 0) {
                    throw new ApiException(422, "Insufficient balance. Available: " + money(payer.balance()) + ".");
                }

                BigDecimal payerBalance = payer.balance().subtract(amount);
                BigDecimal requesterBalance = requester.balance().add(amount);
                updateBalance(conn, payer.accountId(), payerBalance);
                updateBalance(conn, requester.accountId(), requesterBalance);

                long txId = insertTransaction(conn, payer.accountId(), requester.accountId(), "TRANSFER",
                        amount, "SUCCESS", idempotencyKey, "Payment request #" + reqId + " settled");
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE payment_requests SET status = 'PAID', settled_transaction_id = ? WHERE request_id = ?")) {
                    ps.setLong(1, txId);
                    ps.setLong(2, reqId);
                    ps.executeUpdate();
                }
                conn.commit();

                recordSecurityEvent(userId, null, String.valueOf(txId), "PAYMENT_REQUEST_SETTLEMENT",
                        SecurityEvent.VerificationStatus.SUCCESS, "WEB_PAYMENT_REQUEST_PAID", null);
                evaluateAndPersistAlerts(userId, String.valueOf(payer.accountId()));

                Map<String, Object> response = receipt(txId, amount, payerBalance, "TRANSFER",
                        "Payment request settled", payer.currency());
                response.put("requestId", requestId);
                return response;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    public Map<String, Object> rejectPaymentRequest(String userId, String requestId) {
        requireUser(userId);
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                long reqId = WebUtil.positiveId(requestId, "request ID");
                long requesterAccountId;
                long payerAccountId;
                String status;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT requester_account_id, payer_account_id, status FROM payment_requests WHERE request_id = ? FOR UPDATE")) {
                    ps.setLong(1, reqId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ApiException(404, "Payment request not found.");
                        }
                        requesterAccountId = rs.getLong("requester_account_id");
                        payerAccountId = rs.getLong("payer_account_id");
                        status = rs.getString("status");
                    }
                }
                AccountRow me = lockAccountByUser(conn, Long.parseLong(userId));
                boolean isPayer = me.accountId() == payerAccountId;
                boolean isRequester = me.accountId() == requesterAccountId;
                if (!isPayer && !isRequester) {
                    throw new ApiException(403, "You are not a participant in this payment request.");
                }
                if (!"PENDING".equalsIgnoreCase(status)) {
                    throw new ApiException(409, "This payment request is no longer pending.");
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE payment_requests SET status = 'REJECTED' WHERE request_id = ?")) {
                    ps.setLong(1, reqId);
                    ps.executeUpdate();
                }
                conn.commit();
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("ok", true);
                response.put("requestId", requestId);
                response.put("status", "REJECTED");
                response.put("message", isPayer ? "Payment request rejected." : "Payment request cancelled.");
                return response;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    // ------------------------------------------------------------------
    // Spending limits and analytics
    // ------------------------------------------------------------------

    public Map<String, Object> limits(String userId) {
        return dbCall(() -> limitsInternal(userId));
    }

    private Map<String, Object> limitsInternal(String userId) {
        SchemaEnsurer.ensureIfConfigured();
        User user = requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));
        JdbcSpendingLimitDao limitDao = new JdbcSpendingLimitDao();
        evaluateAndPersistAlerts(userId, account.getAccountId());
        List<SpendingLimit> limits = limitDao.findByAccountId(account.getAccountId());
        List<SpendingAlert> alertList;
        try {
            alertList = limitDao.findAlertsByUserId(userId);
        } catch (Exception e) {
            DbErrorInfo.log("spending alerts read", e);
            alertList = Collections.emptyList();
        }
        List<Map<String, Object>> alertsMapped = new ArrayList<>(alertList.size());
        for (SpendingAlert alert : alertList) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("alertId", alert.getAlertId());
            a.put("limitType", alert.getLimitType() == null ? null : alert.getLimitType().name());
            a.put("thresholdPercent", alert.getThresholdPercent());
            a.put("currentSpent", alert.getCurrentSpent());
            a.put("limitAmount", alert.getLimitAmount());
            a.put("message", alert.getMessage());
            a.put("periodIdentifier", alert.getPeriodIdentifier());
            a.put("timestamp", alert.getTimestamp() == null ? null : alert.getTimestamp().toString());
            alertsMapped.add(a);
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (SpendingLimitType type : SpendingLimitType.values()) {
            SpendingLimit limit = limits.stream()
                    .filter(l -> l.getLimitType() == type)
                    .findFirst()
                    .orElse(null);
            BigDecimal limitAmount = limit != null ? limit.getLimitAmount() : BigDecimal.ZERO;
            BigDecimal spent = spentForPeriod(account.getAccountId(), type);
            BigDecimal remaining = limitAmount.compareTo(BigDecimal.ZERO) > 0
                    ? limitAmount.subtract(spent).max(BigDecimal.ZERO)
                    : BigDecimal.ZERO;
            int percent = limitAmount.compareTo(BigDecimal.ZERO) > 0
                    ? spent.multiply(BigDecimal.valueOf(100)).divide(limitAmount, 0, java.math.RoundingMode.HALF_UP).intValue()
                    : 0;
            String warning = null;
            if (limitAmount.compareTo(BigDecimal.ZERO) > 0) {
                if (percent >= 100) {
                    warning = "Limit exceeded";
                } else if (percent >= 80) {
                    warning = "80% of limit used";
                } else if (percent >= 50) {
                    warning = "50% of limit used";
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("type", type.name());
            row.put("label", type.getDisplayName());
            row.put("limitAmount", limitAmount);
            row.put("spent", spent);
            row.put("remaining", remaining);
            row.put("percent", percent);
            row.put("warning", warning);
            row.put("configured", limit != null);
            rows.add(row);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("accountId", account.getAccountId());
        response.put("currency", account.getCurrency());
        response.put("limits", rows);
        response.put("alerts", alertsMapped);
        return response;
    }

    public Map<String, Object> deleteLimit(String userId, String typeRaw) {
        return dbCall(() -> deleteLimitInternal(userId, typeRaw));
    }

    private Map<String, Object> deleteLimitInternal(String userId, String typeRaw) {
        requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));
        SpendingLimitType type;
        try {
            type = SpendingLimitType.valueOf(String.valueOf(typeRaw).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Invalid limit period type. Use DAILY, WEEKLY, or MONTHLY.");
        }
        new JdbcSpendingLimitDao().deleteByAccountIdAndType(account.getAccountId(), type);
        return limitsInternal(userId);
    }

    public Map<String, Object> saveLimits(String userId, BigDecimal daily, BigDecimal weekly, BigDecimal monthly) {
        requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                upsertLimit(conn, Long.parseLong(account.getAccountId()), "DAILY", daily);
                upsertLimit(conn, Long.parseLong(account.getAccountId()), "WEEKLY", weekly);
                upsertLimit(conn, Long.parseLong(account.getAccountId()), "MONTHLY", monthly);
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
        return limits(userId);
    }

    public Map<String, Object> analytics(String userId) {
        return dbCall(() -> analyticsInternal(userId));
    }

    private Map<String, Object> analyticsInternal(String userId) {
        User user = requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));
        List<Transaction> transactions = new JdbcTransactionDao().findByUserId(userId);

        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        BigDecimal totalDeposits = BigDecimal.ZERO;
        BigDecimal totalWithdrawals = BigDecimal.ZERO;
        BigDecimal totalTransfersSent = BigDecimal.ZERO;
        BigDecimal totalTransfersReceived = BigDecimal.ZERO;
        Map<String, BigDecimal> categories = new LinkedHashMap<>();
        Map<String, BigDecimal> monthly = new LinkedHashMap<>();
        Map<String, BigDecimal> daily = new LinkedHashMap<>();

        LocalDate today = LocalDate.now();
        DateTimeFormatter dayFmt = DateTimeFormatter.ofPattern("dd MMM");
        for (int i = 6; i >= 0; i--) {
            daily.put(today.minusDays(i).format(dayFmt), BigDecimal.ZERO);
        }

        YearMonth current = YearMonth.now();
        for (int i = 5; i >= 0; i--) {
            monthly.put(current.minusMonths(i).toString(), BigDecimal.ZERO);
        }

        for (Transaction tx : transactions) {
            if (tx.getStatus() != null && !"SUCCESS".equalsIgnoreCase(tx.getStatus())) {
                continue;
            }
            String direction = direction(tx, account.getAccountId());
            BigDecimal amount = tx.getAmount() == null ? BigDecimal.ZERO : tx.getAmount();
            if ("IN".equals(direction)) {
                income = income.add(amount);
                if (tx.getType() == TransactionType.DEPOSIT) {
                    totalDeposits = totalDeposits.add(amount);
                } else {
                    totalTransfersReceived = totalTransfersReceived.add(amount);
                }
            } else if ("OUT".equals(direction)) {
                expenses = expenses.add(amount);
                if (tx.getType() == TransactionType.WITHDRAWAL) {
                    totalWithdrawals = totalWithdrawals.add(amount);
                } else {
                    totalTransfersSent = totalTransfersSent.add(amount);
                }
                String category = tx.getCategory() != null
                        ? tx.getCategory().getDisplayName()
                        : "Other Expenses";
                categories.merge(category, amount, BigDecimal::add);
                YearMonth key = YearMonth.from(tx.getTimestamp());
                String keyString = key.toString();
                if (monthly.containsKey(keyString)) {
                    monthly.merge(keyString, amount, BigDecimal::add);
                }
                LocalDate txDate = tx.getTimestamp().toLocalDate();
                if (!txDate.isBefore(today.minusDays(6)) && !txDate.isAfter(today)) {
                    daily.merge(txDate.format(dayFmt), amount, BigDecimal::add);
                }
            }
        }

        List<Map<String, Object>> dailyRows = new ArrayList<>();
        daily.forEach((day, amount) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("day", day);
            row.put("amount", amount);
            dailyRows.add(row);
        });

        List<Map<String, Object>> categoryRows = new ArrayList<>();
        categories.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .forEach(e -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("category", e.getKey());
                    row.put("amount", e.getValue());
                    categoryRows.add(row);
                });

        List<Map<String, Object>> monthlyRows = new ArrayList<>();
        monthly.forEach((month, amount) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", month);
            row.put("amount", amount);
            monthlyRows.add(row);
        });

        Map<String, String> acctNumMap = accountNumberMap();
        List<Map<String, Object>> recent = new ArrayList<>();
        for (int i = 0; i < Math.min(8, transactions.size()); i++) {
            recent.add(transactionMap(transactions.get(i), account.getAccountId(), acctNumMap));
        }

        int[] memberCounts = readMemberCounts();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("balance", account.getBalance());
        response.put("income", income);
        response.put("expenses", expenses);
        response.put("net", income.subtract(expenses));
        response.put("totalDeposits", totalDeposits);
        response.put("totalWithdrawals", totalWithdrawals);
        response.put("totalTransfers", totalTransfersSent.add(totalTransfersReceived));
        response.put("totalTransfersSent", totalTransfersSent);
        response.put("totalTransfersReceived", totalTransfersReceived);
        response.put("totalMembers", memberCounts[0]);
        response.put("demoMembers", memberCounts[1]);
        response.put("daily", dailyRows);
        response.put("categories", categoryRows);
        response.put("monthly", monthlyRows);
        response.put("recent", recent);
        response.put("transactionCount", transactions.size());
        return response;
    }

    // ------------------------------------------------------------------
    // Budgets
    // ------------------------------------------------------------------

    public Map<String, Object> budgets(String userId, String periodRaw) {
        return dbCall(() -> budgetsInternal(userId, periodRaw));
    }

    private Map<String, Object> budgetsInternal(String userId, String periodRaw) {
        requireUser(userId);
        Account account = new JdbcAccountDao().findByUserId(userId)
                .orElseThrow(() -> new ApiException(404, "Account not found."));
        String period = normalizePeriod(periodRaw);

        List<Budget> saved = new JdbcBudgetDao().findByUserIdAndPeriod(userId, period);
        List<Transaction> txs = new JdbcTransactionDao().findByUserId(userId);
        Map<TransactionCategory, BigDecimal> spentMap = new LinkedHashMap<>();
        for (Transaction tx : txs) {
            if (tx.getStatus() != null && !"SUCCESS".equalsIgnoreCase(tx.getStatus())) {
                continue;
            }
            if ("OUT".equals(direction(tx, account.getAccountId())) && tx.getTimestamp() != null) {
                String txPeriod = YearMonth.from(tx.getTimestamp()).toString();
                if (period.equals(txPeriod)) {
                    TransactionCategory cat = tx.getCategory() != null ? tx.getCategory() : TransactionCategory.OTHER;
                    spentMap.merge(cat, tx.getAmount() != null ? tx.getAmount() : BigDecimal.ZERO, BigDecimal::add);
                }
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>(saved.size());
        for (Budget b : saved) {
            BigDecimal allocated = b.getAllocatedAmount();
            BigDecimal spent = spentMap.getOrDefault(b.getCategory(), BigDecimal.ZERO);
            BigDecimal remaining = allocated.subtract(spent).max(BigDecimal.ZERO);
            int percent = allocated.compareTo(BigDecimal.ZERO) > 0
                    ? spent.multiply(BigDecimal.valueOf(100)).divide(allocated, 0, RoundingMode.HALF_UP).intValue()
                    : 0;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("budgetId", b.getBudgetId());
            row.put("category", b.getCategory().name());
            row.put("categoryLabel", b.getCategory().getDisplayName());
            row.put("allocatedAmount", allocated);
            row.put("spent", spent);
            row.put("remaining", remaining);
            row.put("percent", percent);
            row.put("period", b.getPeriod());
            rows.add(row);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("period", period);
        response.put("currency", account.getCurrency());
        response.put("budgets", rows);
        return response;
    }

    public Map<String, Object> saveBudget(String userId, String categoryRaw, BigDecimal amount, String periodRaw) {
        return dbCall(() -> saveBudgetInternal(userId, categoryRaw, amount, periodRaw));
    }

    private Map<String, Object> saveBudgetInternal(String userId, String categoryRaw, BigDecimal amount, String periodRaw) {
        requireUser(userId);
        TransactionCategory category;
        try {
            category = TransactionCategory.valueOf(String.valueOf(categoryRaw).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Invalid budget category.");
        }
        String period = normalizePeriod(periodRaw);
        JdbcBudgetDao dao = new JdbcBudgetDao();
        dao.save(new Budget(null, userId, category, amount, period));
        return budgetsInternal(userId, period);
    }

    public Map<String, Object> deleteBudget(String userId, String budgetId, String periodRaw) {
        return dbCall(() -> {
            requireUser(userId);
            long id = WebUtil.positiveId(budgetId, "budget ID");
            if (!new JdbcBudgetDao().delete(String.valueOf(id), userId)) {
                throw new ApiException(404, "Budget not found.");
            }
            return budgetsInternal(userId, periodRaw);
        });
    }

    // ------------------------------------------------------------------
    // Contacts
    // ------------------------------------------------------------------

    public List<Map<String, Object>> contacts(String userId) {
        return dbCall(() -> contactsInternal(userId));
    }

    private List<Map<String, Object>> contactsInternal(String userId) {
        requireUser(userId);
        List<Contact> list = new JdbcContactDao().findByOwnerUserId(userId);
        List<Map<String, Object>> result = new ArrayList<>(list.size());
        for (Contact c : list) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("contactId", c.getContactId());
            row.put("contactUserId", c.getContactUserId());
            row.put("name", c.getName());
            row.put("mobileNumber", c.getMobileNumber());
            row.put("paymentId", c.getPaymentId());
            row.put("avatarColor", c.getAvatarColor());
            result.add(row);
        }
        return result;
    }

    public Map<String, Object> addContact(String userId, String identifier, String alias) {
        if (identifier == null || identifier.isBlank()) {
            throw new ApiException(400, "Account number, email or phone number is required.");
        }
        requireUser(userId);
        try (Connection conn = DatabaseConnection.getConnection()) {
            Recipient target = resolveRecipient(conn, identifier);
            if (target.userId() == Long.parseLong(userId)) {
                throw new ApiException(400, "You cannot add yourself as a contact.");
            }
            User targetUser = new JdbcUserDao().findById(String.valueOf(target.userId()))
                    .orElseThrow(() -> new ApiException(404, "Target user not found."));
            String displayName = (alias != null && !alias.isBlank()) ? alias.trim() : target.fullName();
            if (displayName.length() > 120) {
                displayName = displayName.substring(0, 120);
            }
            String mobile = targetUser.getPhone() != null ? targetUser.getPhone() : target.accountNumber();
            String paymentHandle = targetUser.getEmail();

            JdbcContactDao contactDao = new JdbcContactDao();
            for (Contact existing : contactDao.findByOwnerUserId(userId)) {
                if (existing.getContactUserId().equals(String.valueOf(target.userId()))) {
                    throw new ApiException(409, "This user is already in your contacts.");
                }
            }

            contactDao.save(new Contact(null, userId, String.valueOf(target.userId()),
                    displayName, mobile, paymentHandle, "#087F5B"));

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("ok", true);
            response.put("contacts", contactsInternal(userId));
            return response;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    public Map<String, Object> deleteContact(String userId, String contactId) {
        return dbCall(() -> {
            requireUser(userId);
            long id = WebUtil.positiveId(contactId, "contact ID");
            JdbcContactDao dao = new JdbcContactDao();
            Contact c = dao.findById(String.valueOf(id))
                    .orElseThrow(() -> new ApiException(404, "Contact not found."));
            if (!userId.equals(c.getOwnerUserId())) {
                throw new ApiException(404, "Contact not found.");
            }
            dao.delete(String.valueOf(id));
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("ok", true);
            response.put("contacts", contactsInternal(userId));
            return response;
        });
    }

    // ------------------------------------------------------------------
    // Chat & in-chat payment requests
    // ------------------------------------------------------------------

    public List<Map<String, Object>> chatPeers(String userId) {
        return dbCall(() -> chatPeersInternal(userId));
    }

    private List<Map<String, Object>> chatPeersInternal(String userId) {
        requireUser(userId);
        long uid = Long.parseLong(userId);
        Map<String, Map<String, Object>> peers = new LinkedHashMap<>();

        for (Contact c : new JdbcContactDao().findByOwnerUserId(userId)) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("userId", c.getContactUserId());
            p.put("fullName", c.getName());
            p.put("identifier", c.getPaymentId());
            peers.put(c.getContactUserId(), p);
        }

        String sql = "SELECT DISTINCT CASE WHEN m.sender_user_id = ? THEN m.receiver_user_id ELSE m.sender_user_id END AS peer_id, " +
                     "       u.full_name, u.email " +
                     "FROM chat_messages m " +
                     "JOIN users u ON u.user_id = CASE WHEN m.sender_user_id = ? THEN m.receiver_user_id ELSE m.sender_user_id END " +
                     "WHERE m.sender_user_id = ? OR m.receiver_user_id = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, uid);
            ps.setLong(2, uid);
            ps.setLong(3, uid);
            ps.setLong(4, uid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String peerId = String.valueOf(rs.getLong("peer_id"));
                    peers.computeIfAbsent(peerId, k -> {
                        try {
                            Map<String, Object> p = new LinkedHashMap<>();
                            p.put("userId", peerId);
                            p.put("fullName", rs.getString("full_name"));
                            p.put("identifier", rs.getString("email"));
                            return p;
                        } catch (SQLException e) {
                            throw new RuntimeException(e);
                        }
                    });
                }
            }
        } catch (SQLException e) {
            throw databaseError(e);
        }
        return new ArrayList<>(peers.values());
    }

    public Map<String, Object> chatConversation(String userId, String peerUserIdRaw) {
        return dbCall(() -> {
            requireUser(userId);
            long peerId = WebUtil.positiveId(peerUserIdRaw, "peer user ID");
            if (String.valueOf(peerId).equals(userId)) {
                throw new ApiException(400, "Cannot open chat with yourself.");
            }
            User peer = new JdbcUserDao().findById(String.valueOf(peerId))
                    .orElseThrow(() -> new ApiException(404, "User not found."));
            List<ChatMessage> msgs = new JdbcChatDao().findConversation(userId, String.valueOf(peerId));
            List<Map<String, Object>> rows = new ArrayList<>(msgs.size());
            for (ChatMessage m : msgs) {
                rows.add(chatMessageMap(m, userId));
            }
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("ok", true);
            response.put("peer", Map.of(
                    "userId", peer.getUserId(),
                    "fullName", peer.getFullName(),
                    "email", peer.getEmail()
            ));
            response.put("messages", rows);
            return response;
        });
    }

    public Map<String, Object> sendChatMessage(String userId, String peerUserIdRaw, String text, BigDecimal requestAmount) {
        return dbCall(() -> {
            requireUser(userId);
            long peerId = WebUtil.positiveId(peerUserIdRaw, "peer user ID");
            if (String.valueOf(peerId).equals(userId)) {
                throw new ApiException(400, "Cannot send message to yourself.");
            }
            if (text == null || text.isBlank()) {
                throw new ApiException(400, "Message text is required.");
            }
            String trimmed = text.trim();
            if (trimmed.length() > 500) {
                throw new ApiException(400, "Message must be 500 characters or fewer.");
            }
            new JdbcUserDao().findById(String.valueOf(peerId))
                    .orElseThrow(() -> new ApiException(404, "Recipient user not found."));
            boolean isReq = requestAmount != null;
            new JdbcChatDao().save(new ChatMessage(
                    null, userId, String.valueOf(peerId), trimmed,
                    LocalDateTime.now(), isReq, requestAmount, isReq ? "PENDING" : null, null
            ));
            return chatConversation(userId, String.valueOf(peerId));
        });
    }

    public Map<String, Object> payChatRequest(String userId, String messageIdRaw, String password, String clientIdempotencyKey) {
        User user = requireUser(userId);
        confirmPassword(user, password);
        long messageId = WebUtil.positiveId(messageIdRaw, "message ID");
        String idempotencyKey = normalizeIdempotencyKey(clientIdempotencyKey, "web-chat-");

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                long senderUserId;
                long receiverUserId;
                boolean isReq;
                BigDecimal amount;
                String status;
                String msgText;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT sender_user_id, receiver_user_id, message_text, is_payment_request, request_amount, request_status " +
                        "FROM chat_messages WHERE message_id = ? FOR UPDATE")) {
                    ps.setLong(1, messageId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ApiException(404, "Chat payment request not found.");
                        }
                        senderUserId = rs.getLong("sender_user_id");
                        receiverUserId = rs.getLong("receiver_user_id");
                        msgText = rs.getString("message_text");
                        isReq = rs.getBoolean("is_payment_request");
                        amount = rs.getBigDecimal("request_amount");
                        status = rs.getString("request_status");
                    }
                }
                if (receiverUserId != Long.parseLong(userId)) {
                    throw new ApiException(403, "Only the recipient of this chat request can pay it.");
                }
                if (!isReq || !"PENDING".equalsIgnoreCase(status) || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new ApiException(409, "This chat payment request is no longer pending.");
                }

                AccountRow payer = lockAccountByUser(conn, Long.parseLong(userId));
                AccountRow requester = lockAccountByUser(conn, senderUserId);
                // Re-lock deterministically if needed
                requester = lockAccountById(conn, requester.accountId(), payer.accountId());

                if (payer.balance().compareTo(amount) < 0) {
                    throw new ApiException(422, "Insufficient balance. Available: " + money(payer.balance()) + ".");
                }
                BigDecimal payerBalance = payer.balance().subtract(amount);
                BigDecimal requesterBalance = requester.balance().add(amount);
                updateBalance(conn, payer.accountId(), payerBalance);
                updateBalance(conn, requester.accountId(), requesterBalance);

                String desc = "Settled chat request: " + (msgText != null ? msgText : "#" + messageId);
                if (desc.length() > 255) desc = desc.substring(0, 255);
                long txId = insertTransaction(conn, payer.accountId(), requester.accountId(), "TRANSFER",
                        amount, "SUCCESS", idempotencyKey, desc);
                String ref = String.format("FTX-%08d", txId);

                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE chat_messages SET request_status = 'PAID', reference_number = ? WHERE message_id = ?")) {
                    ps.setString(1, ref);
                    ps.setLong(2, messageId);
                    ps.executeUpdate();
                }
                conn.commit();

                recordSecurityEvent(userId, null, String.valueOf(txId), "CHAT_PAYMENT_SETTLEMENT",
                        SecurityEvent.VerificationStatus.SUCCESS, "WEB_CHAT_REQUEST_PAID", null);
                evaluateAndPersistAlerts(userId, String.valueOf(payer.accountId()));

                Map<String, Object> response = receipt(txId, amount, payerBalance, "TRANSFER", desc, payer.currency());
                response.put("messageId", String.valueOf(messageId));
                return response;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    public Map<String, Object> cancelChatRequest(String userId, String messageIdRaw) {
        return dbCall(() -> {
            requireUser(userId);
            long messageId = WebUtil.positiveId(messageIdRaw, "message ID");
            JdbcChatDao dao = new JdbcChatDao();
            ChatMessage msg = dao.findById(String.valueOf(messageId))
                    .orElseThrow(() -> new ApiException(404, "Chat payment request not found."));
            if (!userId.equals(msg.getSenderUserId()) && !userId.equals(msg.getReceiverUserId())) {
                throw new ApiException(403, "You are not a participant in this chat request.");
            }
            if (!msg.isPaymentRequest() || !"PENDING".equalsIgnoreCase(msg.getRequestStatus())) {
                throw new ApiException(409, "This chat payment request is no longer pending.");
            }
            msg.setRequestStatus("CANCELLED");
            dao.update(msg);
            String peerId = userId.equals(msg.getSenderUserId()) ? msg.getReceiverUserId() : msg.getSenderUserId();
            return chatConversation(userId, peerId);
        });
    }

    // ------------------------------------------------------------------
    // Members Directory (searchable, public account identifiers only)
    // ------------------------------------------------------------------

    public Map<String, Object> members(String currentUserId, String searchQuery) {
        return dbCall(() -> membersInternal(currentUserId, searchQuery));
    }

    private Map<String, Object> membersInternal(String currentUserId, String searchQuery) {
        requireUser(currentUserId);
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        String sql = "SELECT u.user_id, u.full_name, u.email, u.phone, u.account_status, " +
                     "       a.account_number, a.currency, u.created_at " +
                     "FROM users u " +
                     "JOIN accounts a ON a.user_id = u.user_id " +
                     "WHERE u.account_status = 'ACTIVE' " +
                     "ORDER BY (u.email LIKE '%@demo.fintrack.in') DESC, u.user_id ASC";
        List<Map<String, Object>> allRows = new ArrayList<>();
        int total = 0;
        int demoCount = 0;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                total++;
                String uid = String.valueOf(rs.getLong("user_id"));
                String fullName = rs.getString("full_name");
                String email = rs.getString("email");
                String phone = rs.getString("phone");
                String accountNumber = rs.getString("account_number");
                String currency = rs.getString("currency");
                String status = rs.getString("account_status");
                boolean isDemo = email != null && email.toLowerCase(Locale.ROOT).endsWith("@demo.fintrack.in");
                if (isDemo) demoCount++;

                if (!q.isEmpty()) {
                    boolean match = (fullName != null && fullName.toLowerCase(Locale.ROOT).contains(q))
                            || (email != null && email.toLowerCase(Locale.ROOT).contains(q))
                            || (phone != null && phone.toLowerCase(Locale.ROOT).contains(q))
                            || (accountNumber != null && accountNumber.toLowerCase(Locale.ROOT).contains(q));
                    if (!match) continue;
                }

                Map<String, Object> row = new LinkedHashMap<>();
                row.put("userId", uid);
                row.put("fullName", fullName);
                row.put("email", email);
                row.put("phone", phone);
                row.put("accountNumber", accountNumber);
                row.put("currency", currency);
                row.put("accountStatus", status);
                row.put("demoMember", isDemo);
                row.put("self", uid.equals(currentUserId));
                allRows.add(row);
            }
        } catch (SQLException e) {
            throw databaseError(e);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("totalMembers", total);
        response.put("demoMembers", demoCount);
        response.put("members", allRows);
        return response;
    }

    public Map<String, Object> health() {
        boolean reachable = DatabaseConnection.isReachable();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        response.put("status", "ok");
        response.put("database", reachable ? "connected" : "unavailable");
        response.put("databaseTarget", "fintrack_new");
        response.put("time", LocalDateTime.now().toString());
        if (reachable) {
            int[] counts = readMemberCounts();
            response.put("memberCount", counts[0]);
            response.put("demoMemberCount", counts[1]);
        } else {
            response.put("message", "MySQL is unreachable or FINTRACK_DB_PASSWORD is not configured.");
            // Safe category only: never SQL text, credentials or connection details.
            response.put("reason", DbErrorInfo.classify(DatabaseConnection.getLastConnectionError()));
        }
        return response;
    }

    // ------------------------------------------------------------------
    // Internal helpers
    // ------------------------------------------------------------------

    private User requireUser(String userId) {
        try {
            return new JdbcUserDao().findById(userId)
                    .orElseThrow(() -> new ApiException(401, "Session user no longer exists."));
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    private void confirmPassword(User user, String password) {
        if (password == null || password.isBlank()) {
            throw new ApiException(400, "Password confirmation is required for this operation.");
        }
        try {
            if (!PasswordSecurityUtil.verifyPassword(password, user)) {
                throw new ApiException(401, "Password confirmation failed.");
            }
        } catch (ApiException e) {
            throw e;
        } catch (SecurityException e) {
            throw new ApiException(401, "Password confirmation failed.");
        }
    }

    private AccountRow lockAccountByUser(Connection conn, long userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT account_id, user_id, account_number, balance, currency " +
                        "FROM accounts WHERE user_id = ? FOR UPDATE")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ApiException(404, "Account not found.");
                }
                return accountRow(rs);
            }
        }
    }

    private AccountRow lockAccountById(Connection conn, long accountId, long alreadyLockedAccountId) throws SQLException {
        if (accountId == alreadyLockedAccountId) {
            return lockAccountById(conn, accountId);
        }
        // Lock in a deterministic order to avoid deadlocks between concurrent transfers.
        long first = Math.min(accountId, alreadyLockedAccountId);
        long second = Math.max(accountId, alreadyLockedAccountId);
        Map<Long, AccountRow> locked = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT account_id, user_id, account_number, balance, currency " +
                        "FROM accounts WHERE account_id IN (?, ?) ORDER BY account_id FOR UPDATE")) {
            ps.setLong(1, first);
            ps.setLong(2, second);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    AccountRow row = accountRow(rs);
                    locked.put(row.accountId(), row);
                }
            }
        }
        AccountRow row = locked.get(accountId);
        if (row == null) {
            throw new ApiException(404, "Recipient account not found.");
        }
        return row;
    }

    private AccountRow lockAccountById(Connection conn, long accountId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT account_id, user_id, account_number, balance, currency " +
                        "FROM accounts WHERE account_id = ? FOR UPDATE")) {
            ps.setLong(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ApiException(404, "Account not found.");
                }
                return accountRow(rs);
            }
        }
    }

    private AccountRow accountRow(ResultSet rs) throws SQLException {
        return new AccountRow(
                rs.getLong("account_id"),
                rs.getLong("user_id"),
                rs.getString("account_number"),
                rs.getBigDecimal("balance"),
                rs.getString("currency")
        );
    }

    private void updateBalance(Connection conn, long accountId, BigDecimal balance) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE accounts SET balance = ? WHERE account_id = ?")) {
            ps.setBigDecimal(1, balance);
            ps.setLong(2, accountId);
            if (ps.executeUpdate() != 1) {
                throw new SQLException("Balance update affected an unexpected number of rows.");
            }
        }
    }

    private long insertTransaction(Connection conn, Long senderAccountId, Long receiverAccountId,
                                   String type, BigDecimal amount, String status,
                                   String idempotencyKey, String description) throws SQLException {
        String sql = "INSERT INTO transactions (sender_account_id, receiver_account_id, transaction_type, " +
                "amount, status, idempotency_key, description, created_at, completed_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), NOW())";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            if (senderAccountId == null) {
                ps.setNull(1, java.sql.Types.BIGINT);
            } else {
                ps.setLong(1, senderAccountId);
            }
            if (receiverAccountId == null) {
                ps.setNull(2, java.sql.Types.BIGINT);
            } else {
                ps.setLong(2, receiverAccountId);
            }
            ps.setString(3, type);
            ps.setBigDecimal(4, amount);
            ps.setString(5, status);
            ps.setString(6, idempotencyKey);
            ps.setString(7, description);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        }
        throw new SQLException("Transaction insert did not return a generated key.");
    }

    private Optional<Long> findTransactionId(Connection conn, String idempotencyKey) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT transaction_id FROM transactions WHERE idempotency_key = ?")) {
            ps.setString(1, idempotencyKey);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(rs.getLong(1));
                }
            }
        }
        return Optional.empty();
    }

    private Map<String, Object> existingReceipt(Connection conn, long transactionId, long userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT t.transaction_id, t.amount, t.transaction_type, t.description, " +
                        "       a.balance, a.currency " +
                        "FROM transactions t " +
                        "JOIN accounts a ON a.user_id = ? " +
                        "WHERE t.transaction_id = ? AND (t.sender_account_id = a.account_id OR t.receiver_account_id = a.account_id)")) {
            ps.setLong(1, userId);
            ps.setLong(2, transactionId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return receipt(
                            rs.getLong("transaction_id"),
                            rs.getBigDecimal("amount"),
                            rs.getBigDecimal("balance"),
                            rs.getString("transaction_type"),
                            rs.getString("description"),
                            rs.getString("currency")
                    );
                }
            }
        }
        return new LinkedHashMap<>();
    }

    private Recipient resolveRecipient(Connection conn, String identifier) throws SQLException {
        String raw = identifier == null ? "" : identifier.trim();
        // Phone numbers are stored as digits, but people type them with spaces,
        // dashes, brackets or a leading +. Compare on digits as a fallback.
        String digits = raw.replaceAll("[^0-9]", "");
        String sql = "SELECT a.account_id, a.user_id, a.account_number, u.full_name " +
                "FROM accounts a JOIN users u ON a.user_id = u.user_id " +
                "WHERE a.account_number = ? OR u.email = ? OR u.phone = ? " +
                "OR (? <> '' AND u.phone IS NOT NULL AND REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(" +
                "u.phone, ' ', ''), '-', ''), '(', ''), ')', ''), '+', '') = ?) LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, raw);
            ps.setString(2, raw);
            ps.setString(3, raw);
            ps.setString(4, digits);
            ps.setString(5, digits);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ApiException(404,
                            "No FinTrack account matches that recipient. Use the account number, "
                                    + "email address or phone number exactly as registered — "
                                    + "display names are not supported.");
                }
                return new Recipient(
                        rs.getLong("account_id"),
                        rs.getLong("user_id"),
                        rs.getString("account_number"),
                        rs.getString("full_name")
                );
            }
        }
    }

    private void upsertLimit(Connection conn, long accountId, String periodType, BigDecimal amount) throws SQLException {
        if (amount == null) {
            return;
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(400, periodType + " limit must be greater than zero.");
        }
        String sql = "INSERT INTO spending_limits (account_id, period_type, limit_amount, updated_at) " +
                "VALUES (?, ?, ?, NOW()) " +
                "ON DUPLICATE KEY UPDATE limit_amount = VALUES(limit_amount), updated_at = NOW()";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, accountId);
            ps.setString(2, periodType);
            ps.setBigDecimal(3, amount);
            ps.executeUpdate();
        }
    }

    private BigDecimal spentForPeriod(String accountId, SpendingLimitType type) {
        LocalDateTime from = switch (type) {
            case DAILY -> LocalDate.now().atStartOfDay();
            case WEEKLY -> LocalDate.now()
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay();
            case MONTHLY -> LocalDate.now().withDayOfMonth(1).atStartOfDay();
        };
        String sql = "SELECT COALESCE(SUM(amount), 0) AS spent FROM transactions " +
                "WHERE sender_account_id = ? AND status = 'SUCCESS' " +
                "AND transaction_type IN ('TRANSFER','WITHDRAWAL','EXPENSE','PAYMENT_REQUEST') " +
                "AND created_at >= ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, Long.parseLong(accountId));
            ps.setTimestamp(2, Timestamp.valueOf(from));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BigDecimal spent = rs.getBigDecimal("spent");
                    return spent == null ? BigDecimal.ZERO : spent;
                }
            }
        } catch (SQLException e) {
            throw databaseError(e);
        }
        return BigDecimal.ZERO;
    }

    private Map<String, Object> userMap(User user) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userId", user.getUserId());
        map.put("fullName", user.getFullName());
        map.put("email", user.getEmail());
        map.put("phone", user.getPhone());
        map.put("accountStatus", user.getAccountStatus());
        map.put("createdAt", user.getCreatedAt() == null ? null : user.getCreatedAt().toString());
        return map;
    }

    private Map<String, Object> accountMap(Account account, String status) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("accountId", account.getAccountId());
        map.put("accountNumber", account.getAccountNumber());
        map.put("balance", account.getBalance());
        map.put("currency", account.getCurrency());
        map.put("status", status);
        map.put("createdAt", account.getCreatedAt() == null ? null : account.getCreatedAt().toString());
        return map;
    }

    private Map<String, Object> transactionMap(Transaction tx, String myAccountId, Map<String, String> acctNumMap) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("transactionId", tx.getTransactionId());
        map.put("reference", tx.getReferenceNumber());
        map.put("amount", tx.getAmount());
        map.put("type", tx.getType() == null ? null : tx.getType().name());
        map.put("typeLabel", tx.getType() == null ? null : tx.getType().getDisplayName());
        map.put("category", tx.getCategory() == null ? null : tx.getCategory().name());
        map.put("categoryLabel", tx.getCategory() == null ? null : tx.getCategory().getDisplayName());
        map.put("status", tx.getStatus());
        map.put("description", tx.getDescription());
        map.put("timestamp", tx.getTimestamp() == null ? null : tx.getTimestamp().toString());
        String direction = direction(tx, myAccountId);
        map.put("direction", direction);
        map.put("counterparty", "IN".equals(direction) ? tx.getSenderName() : tx.getReceiverName());
        map.put("senderName", tx.getSenderName());
        map.put("receiverName", tx.getReceiverName());
        map.put("senderAccountId", tx.getSenderAccountId());
        map.put("receiverAccountId", tx.getReceiverAccountId());
        map.put("senderAccountNumber", tx.getSenderAccountId() == null ? null : acctNumMap.get(tx.getSenderAccountId()));
        map.put("receiverAccountNumber", tx.getReceiverAccountId() == null ? null : acctNumMap.get(tx.getReceiverAccountId()));
        map.put("consumption", tx.getType() == TransactionType.EXPENSE);
        return map;
    }

    private Map<String, String> accountNumberMap() {
        Map<String, String> map = new LinkedHashMap<>();
        String sql = "SELECT account_id, account_number FROM accounts";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(String.valueOf(rs.getLong("account_id")), rs.getString("account_number"));
            }
        } catch (SQLException e) {
            DbErrorInfo.log("account number lookup", e);
        }
        return map;
    }

    private int[] readMemberCounts() {
        String sql = "SELECT COUNT(*) AS total, " +
                     "COALESCE(SUM(CASE WHEN email LIKE '%@demo.fintrack.in' THEN 1 ELSE 0 END), 0) AS demo " +
                     "FROM users WHERE account_status = 'ACTIVE'";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return new int[]{rs.getInt("total"), rs.getInt("demo")};
            }
        } catch (SQLException e) {
            DbErrorInfo.log("member count query", e);
        }
        return new int[]{0, 0};
    }

    private String direction(Transaction tx, String myAccountId) {
        boolean sender = myAccountId.equals(tx.getSenderAccountId());
        boolean receiver = myAccountId.equals(tx.getReceiverAccountId());
        if (receiver && !sender) {
            return "IN";
        }
        if (sender) {
            return "OUT";
        }
        return "INFO";
    }

    private Map<String, Object> paymentRequestMapping(ResultSet rs, String myAccountId) throws SQLException {
        long requestId = rs.getLong("request_id");
        long requesterAccountId = rs.getLong("requester_account_id");
        long payerAccountId = rs.getLong("payer_account_id");
        String status = rs.getString("status");
        LocalDateTime expiresAt = rs.getTimestamp("expires_at") == null
                ? null : rs.getTimestamp("expires_at").toLocalDateTime();
        boolean expired = expiresAt != null && LocalDateTime.now().isAfter(expiresAt)
                && "PENDING".equalsIgnoreCase(status);
        String direction = String.valueOf(requesterAccountId).equals(myAccountId) ? "OUTGOING" : "INCOMING";
        boolean outgoing = "OUTGOING".equals(direction);
        String counterparty = outgoing
                ? rs.getString("payer_name")
                : rs.getString("requester_name");
        String counterpartyAccount = outgoing
                ? rs.getString("payer_account_number")
                : rs.getString("requester_account_number");

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("requestId", String.valueOf(requestId));
        map.put("amount", rs.getBigDecimal("amount"));
        map.put("status", status);
        map.put("direction", direction);
        map.put("counterparty", counterparty);
        map.put("counterpartyAccountNumber", counterpartyAccount);
        map.put("requesterName", rs.getString("requester_name"));
        map.put("payerName", rs.getString("payer_name"));
        map.put("expiresAt", expiresAt == null ? null : expiresAt.toString());
        map.put("createdAt", rs.getTimestamp("created_at") == null
                ? null : rs.getTimestamp("created_at").toLocalDateTime().toString());
        map.put("settledTransactionId", rs.getObject("settled_transaction_id") == null
                ? null : String.valueOf(rs.getLong("settled_transaction_id")));
        map.put("expired", expired);
        map.put("canAccept", "INCOMING".equals(direction) && "PENDING".equalsIgnoreCase(status) && !expired);
        map.put("canReject", "PENDING".equalsIgnoreCase(status));
        return map;
    }

    private Map<String, Object> receipt(long transactionId, BigDecimal amount, BigDecimal balance,
                                        String type, String description, String currency) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ok", true);
        map.put("transactionId", String.valueOf(transactionId));
        map.put("reference", String.format("FTX-%08d", transactionId));
        map.put("amount", amount);
        map.put("balance", balance);
        map.put("currency", currency == null ? "INR" : currency);
        map.put("type", type);
        map.put("description", description);
        map.put("timestamp", LocalDateTime.now().toString());
        return map;
    }

    private String normalizeMethod(String method, String fallback) {
        if (method == null || method.isBlank()) {
            return fallback;
        }
        String normalized = method.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        return switch (normalized) {
            case "UPI" -> "UPI";
            case "DEBIT_CARD", "CARD" -> "Debit card";
            case "NET_BANKING", "NETBANKING" -> "Net banking";
            case "BRANCH", "BANK_BRANCH" -> "Bank branch";
            case "ATM" -> "ATM";
            default -> fallback;
        };
    }

    private String normalizeIdempotencyKey(String provided, String prefix) {
        if (provided != null && !provided.isBlank()) {
            String trimmed = provided.trim();
            return trimmed.length() > 100 ? trimmed.substring(0, 100) : trimmed;
        }
        return prefix + UUID.randomUUID();
    }

    private void evaluateAndPersistAlerts(String userId, String accountId) {
        try {
            JdbcSpendingLimitDao dao = new JdbcSpendingLimitDao();
            List<SpendingLimit> limits = dao.findByAccountId(accountId);
            LocalDateTime now = LocalDateTime.now();
            for (SpendingLimit limit : limits) {
                if (limit.getLimitAmount() == null || limit.getLimitAmount().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                SpendingLimitType type = limit.getLimitType();
                String periodKey = switch (type) {
                    case DAILY -> now.format(DateTimeFormatter.ISO_LOCAL_DATE);
                    case WEEKLY -> {
                        int week = now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
                        yield now.getYear() + "-W" + (week < 10 ? "0" + week : week);
                    }
                    case MONTHLY -> now.format(DateTimeFormatter.ofPattern("yyyy-MM"));
                };
                BigDecimal spent = spentForPeriod(accountId, type);
                BigDecimal lim = limit.getLimitAmount();
                int percent = spent.multiply(BigDecimal.valueOf(100))
                        .divide(lim, 0, RoundingMode.HALF_UP).intValue();
                int threshold = 0;
                String msg = null;
                if (spent.compareTo(lim) > 0) {
                    threshold = 101;
                    msg = "Your " + type.getDisplayName().toLowerCase(Locale.ROOT)
                            + " has been exceeded by " + money(spent.subtract(lim)) + ".";
                } else if (percent >= 100) {
                    threshold = 100;
                    msg = "You have reached 100% of your " + type.getDisplayName().toLowerCase(Locale.ROOT) + ".";
                } else if (percent >= 80) {
                    threshold = 80;
                    msg = "You have used " + percent + "% of your " + type.getDisplayName().toLowerCase(Locale.ROOT) + ".";
                } else if (percent >= 50) {
                    threshold = 50;
                    msg = "You have reached 50% of your " + type.getDisplayName().toLowerCase(Locale.ROOT) + ".";
                }
                if (threshold > 0 && !dao.hasAlertBeenIssued(userId, type, threshold, periodKey)) {
                    dao.saveAlert(new SpendingAlert(null, userId, type, threshold, spent, lim, msg, now, periodKey));
                }
            }
        } catch (Exception e) {
            DbErrorInfo.log("spending alert evaluation", e);
        }
    }

    private void recordSecurityEvent(String userId, String sessionId, String txId, String actionType,
                                     SecurityEvent.VerificationStatus status, String reasonCode, String detailsJson) {
        try {
            new JdbcSecurityEventDao().save(new SecurityEvent(
                    userId, sessionId, txId, actionType, status, reasonCode, detailsJson
            ));
        } catch (Exception e) {
            DbErrorInfo.log("security event audit", e);
        }
    }

    private String normalizePeriod(String periodRaw) {
        if (periodRaw == null || periodRaw.isBlank()) {
            return YearMonth.now().toString();
        }
        String trimmed = periodRaw.trim();
        if (!trimmed.matches("^\\d{4}-\\d{2}$")) {
            throw new ApiException(400, "Period must be in YYYY-MM format.");
        }
        return trimmed;
    }

    private Map<String, Object> chatMessageMap(ChatMessage m, String myUserId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("messageId", m.getMessageId());
        row.put("senderUserId", m.getSenderUserId());
        row.put("receiverUserId", m.getReceiverUserId());
        row.put("fromMe", myUserId.equals(m.getSenderUserId()));
        row.put("text", m.getText());
        row.put("timestamp", m.getTimestamp() == null ? null : m.getTimestamp().toString());
        row.put("paymentRequest", m.isPaymentRequest());
        row.put("requestAmount", m.getRequestAmount());
        row.put("requestStatus", m.getRequestStatus());
        row.put("referenceNumber", m.getReferenceNumber());
        row.put("canPay", m.isPaymentRequest() && !myUserId.equals(m.getSenderUserId())
                && "PENDING".equalsIgnoreCase(m.getRequestStatus()));
        row.put("canCancel", m.isPaymentRequest() && "PENDING".equalsIgnoreCase(m.getRequestStatus()));
        return row;
    }

    private String money(BigDecimal amount) {
        return "₹" + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private <T> T dbCall(java.util.function.Supplier<T> action) {
        try {
            SchemaEnsurer.ensureIfConfigured();
            return action.get();
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    private void dbRun(Runnable action) {
        try {
            SchemaEnsurer.ensureIfConfigured();
            action.run();
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw databaseError(e);
        }
    }

    // ------------------------------------------------------------------
    // Banking Overview (all demo members + SQL-verified aggregates)
    // ------------------------------------------------------------------

    public Map<String, Object> overview(String userId) {
        return dbCall(() -> overviewInternal(userId));
    }

    private Map<String, Object> overviewInternal(String userId) {
        requireUser(userId);
        List<Map<String, Object>> memberSummaries = new ArrayList<>();
        BigDecimal totalDemoBalance = BigDecimal.ZERO;

        String memberSql =
                "SELECT u.user_id, u.full_name, u.email, a.account_id, a.account_number, a.balance AS current_balance, " +
                "  COALESCE((SELECT SUM(t.amount) FROM transactions t WHERE t.receiver_account_id = a.account_id AND t.transaction_type = 'DEPOSIT' AND t.status = 'SUCCESS'), 0) AS deposits, " +
                "  COALESCE((SELECT SUM(t.amount) FROM transactions t WHERE t.sender_account_id = a.account_id AND t.transaction_type = 'WITHDRAWAL' AND t.status = 'SUCCESS'), 0) AS withdrawals, " +
                "  COALESCE((SELECT SUM(t.amount) FROM transactions t WHERE t.sender_account_id = a.account_id AND t.transaction_type = 'TRANSFER' AND t.status = 'SUCCESS'), 0) AS transfers_sent, " +
                "  COALESCE((SELECT SUM(t.amount) FROM transactions t WHERE t.receiver_account_id = a.account_id AND t.transaction_type IN ('TRANSFER','RECEIVED') AND t.status = 'SUCCESS'), 0) AS transfers_received, " +
                "  COALESCE((SELECT SUM(t.amount) FROM transactions t WHERE t.sender_account_id = a.account_id AND t.transaction_type = 'EXPENSE' AND t.status = 'SUCCESS'), 0) AS expenses, " +
                "  COALESCE((SELECT COUNT(*) FROM transactions t WHERE (t.sender_account_id = a.account_id OR t.receiver_account_id = a.account_id) AND t.status = 'SUCCESS'), 0) AS tx_count " +
                "FROM users u " +
                "JOIN accounts a ON a.user_id = u.user_id " +
                "WHERE u.email LIKE '%@demo.fintrack.in' AND u.account_status = 'ACTIVE' " +
                "ORDER BY a.balance DESC, u.user_id ASC";

        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement(memberSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal bal = safeBd(rs.getBigDecimal("current_balance"));
                    BigDecimal dep = safeBd(rs.getBigDecimal("deposits"));
                    BigDecimal wd = safeBd(rs.getBigDecimal("withdrawals"));
                    BigDecimal sent = safeBd(rs.getBigDecimal("transfers_sent"));
                    BigDecimal rec = safeBd(rs.getBigDecimal("transfers_received"));
                    BigDecimal exp = safeBd(rs.getBigDecimal("expenses"));
                    int txCount = rs.getInt("tx_count");
                    totalDemoBalance = totalDemoBalance.add(bal);

                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("userId", String.valueOf(rs.getLong("user_id")));
                    m.put("fullName", rs.getString("full_name"));
                    m.put("email", rs.getString("email"));
                    m.put("accountNumber", rs.getString("account_number"));
                    m.put("deposits", dep);
                    m.put("withdrawals", wd);
                    m.put("sent", sent);
                    m.put("received", rec);
                    m.put("expenses", exp);
                    m.put("currentBalance", bal);
                    m.put("transactionCount", txCount);
                    memberSummaries.add(m);
                }
            }

            // Aggregate across distinct SUCCESS transactions involving demo accounts (no double-counting)
            String aggSql =
                    "SELECT " +
                    "  COUNT(DISTINCT t.transaction_id) AS total_successful_tx, " +
                    "  COALESCE(SUM(CASE WHEN t.transaction_type = 'DEPOSIT' THEN t.amount ELSE 0 END), 0) AS total_deposits, " +
                    "  COALESCE(SUM(CASE WHEN t.transaction_type = 'WITHDRAWAL' THEN t.amount ELSE 0 END), 0) AS total_withdrawals, " +
                    "  COALESCE(SUM(CASE WHEN t.transaction_type = 'EXPENSE' THEN t.amount ELSE 0 END), 0) AS total_expenses, " +
                    "  COALESCE(SUM(CASE WHEN t.transaction_type IN ('TRANSFER','RECEIVED','PAYMENT_REQUEST') THEN t.amount ELSE 0 END), 0) AS total_transfers " +
                    "FROM transactions t " +
                    "WHERE t.status = 'SUCCESS' AND (" +
                    "  EXISTS (SELECT 1 FROM accounts a JOIN users u ON a.user_id = u.user_id WHERE a.account_id = t.sender_account_id AND u.email LIKE '%@demo.fintrack.in') " +
                    "  OR EXISTS (SELECT 1 FROM accounts a JOIN users u ON a.user_id = u.user_id WHERE a.account_id = t.receiver_account_id AND u.email LIKE '%@demo.fintrack.in')" +
                    ")";

            BigDecimal totalDeposits = BigDecimal.ZERO;
            BigDecimal totalWithdrawals = BigDecimal.ZERO;
            BigDecimal totalExpenses = BigDecimal.ZERO;
            BigDecimal totalTransfers = BigDecimal.ZERO;
            int totalSuccessfulTx = 0;
            try (PreparedStatement ps = conn.prepareStatement(aggSql);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    totalSuccessfulTx = rs.getInt("total_successful_tx");
                    totalDeposits = safeBd(rs.getBigDecimal("total_deposits"));
                    totalWithdrawals = safeBd(rs.getBigDecimal("total_withdrawals"));
                    totalExpenses = safeBd(rs.getBigDecimal("total_expenses"));
                    totalTransfers = safeBd(rs.getBigDecimal("total_transfers"));
                }
            }

            // Daily system analytics (past 7 days, SUCCESS only)
            String dailySql =
                    "SELECT DATE(t.created_at) AS d, " +
                    "  COUNT(DISTINCT t.transaction_id) AS tx_count, " +
                    "  COALESCE(SUM(CASE WHEN t.transaction_type = 'DEPOSIT' THEN t.amount ELSE 0 END), 0) AS deposits, " +
                    "  COALESCE(SUM(CASE WHEN t.transaction_type IN ('WITHDRAWAL','EXPENSE','TRANSFER') THEN t.amount ELSE 0 END), 0) AS volume " +
                    "FROM transactions t " +
                    "WHERE t.status = 'SUCCESS' AND t.created_at >= DATE_SUB(CURDATE(), INTERVAL 6 DAY) " +
                    "GROUP BY DATE(t.created_at) ORDER BY d ASC";
            List<Map<String, Object>> dailySeries = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(dailySql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("date", rs.getString("d"));
                    row.put("count", rs.getInt("tx_count"));
                    row.put("deposits", safeBd(rs.getBigDecimal("deposits")));
                    row.put("volume", safeBd(rs.getBigDecimal("volume")));
                    dailySeries.add(row);
                }
            }

            // Monthly system analytics (past 6 months, SUCCESS only)
            String monthlySql =
                    "SELECT DATE_FORMAT(t.created_at, '%Y-%m') AS m, " +
                    "  COUNT(DISTINCT t.transaction_id) AS tx_count, " +
                    "  COALESCE(SUM(CASE WHEN t.transaction_type = 'DEPOSIT' THEN t.amount ELSE 0 END), 0) AS deposits, " +
                    "  COALESCE(SUM(CASE WHEN t.transaction_type IN ('WITHDRAWAL','EXPENSE','TRANSFER') THEN t.amount ELSE 0 END), 0) AS volume " +
                    "FROM transactions t " +
                    "WHERE t.status = 'SUCCESS' AND t.created_at >= DATE_SUB(CURDATE(), INTERVAL 5 MONTH) " +
                    "GROUP BY DATE_FORMAT(t.created_at, '%Y-%m') ORDER BY m ASC";
            List<Map<String, Object>> monthlySeries = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(monthlySql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("month", rs.getString("m"));
                    row.put("count", rs.getInt("tx_count"));
                    row.put("deposits", safeBd(rs.getBigDecimal("deposits")));
                    row.put("volume", safeBd(rs.getBigDecimal("volume")));
                    monthlySeries.add(row);
                }
            }

            List<Map<String, Object>> topFive = memberSummaries.subList(0, Math.min(5, memberSummaries.size()));

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("ok", true);
            response.put("totalDemoMembers", memberSummaries.size());
            response.put("totalAvailableBalance", totalDemoBalance);
            response.put("totalDeposits", totalDeposits);
            response.put("totalWithdrawals", totalWithdrawals);
            response.put("totalExpenses", totalExpenses);
            response.put("totalTransfers", totalTransfers);
            response.put("totalSuccessfulTransactions", totalSuccessfulTx);
            response.put("topFiveMembers", topFive);
            response.put("members", memberSummaries);
            response.put("daily", dailySeries);
            response.put("monthly", monthlySeries);
            return response;
        } catch (SQLException e) {
            throw databaseError(e);
        }
    }

    // ------------------------------------------------------------------
    // Financial Insights API (/api/insights)
    // ------------------------------------------------------------------

    public Map<String, Object> insights(String userId) {
        return dbCall(() -> insightsInternal(userId));
    }

    private Map<String, Object> insightsInternal(String userId) {
        Map<String, Object> analytics = analyticsInternal(userId);
        Map<String, Object> limits = limitsInternal(userId);
        Map<String, Object> budgets;
        try {
            budgets = budgetsInternal(userId, YearMonth.now().toString());
        } catch (Exception e) {
            DbErrorInfo.log("insights budgets read", e);
            budgets = Map.of("ok", true, "budgets", List.of());
        }

        List<String> suggestions = new ArrayList<>();
        BigDecimal income = (BigDecimal) analytics.get("income");
        BigDecimal expenses = (BigDecimal) analytics.get("expenses");
        if (income.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal savingsRate = income.subtract(expenses)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(income, 0, RoundingMode.HALF_UP);
            suggestions.add("Current savings ratio is " + savingsRate + "% of total inflows (" + money(income.subtract(expenses)) + " net).");
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cats = (List<Map<String, Object>>) analytics.get("categories");
        if (cats != null && !cats.isEmpty()) {
            Map<String, Object> top = cats.get(0);
            suggestions.add("Highest spending category is " + top.get("category") + " at " + money((BigDecimal) top.get("amount")) + ".");
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> limitRows = (List<Map<String, Object>>) limits.get("limits");
        if (limitRows != null) {
            for (Map<String, Object> row : limitRows) {
                Object warn = row.get("warning");
                if (warn != null) {
                    suggestions.add(row.get("label") + ": " + warn + " (" + row.get("percent") + "% used).");
                }
            }
        }

        Map<String, Object> response = new LinkedHashMap<>(analytics);
        response.put("limits", limits.get("limits"));
        response.put("alerts", limits.get("alerts"));
        response.put("budgets", budgets.get("budgets"));
        response.put("suggestions", suggestions);
        return response;
    }

    private static BigDecimal safeBd(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }

    private ApiException databaseError(Exception e) {
        // Safe, credential-free diagnostics on the server only. The browser
        // always receives the same generic message.
        DbErrorInfo.log("web api", e);
        return new ApiException(503, "The banking database is currently unavailable. Please try again.");
    }
}
