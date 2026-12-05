package fintrack.dao;

import fintrack.model.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Centralized in-memory data store holding FinTrack records.
 * Provides specialized DAO implementations for each domain model.
 * Aligned with MySQL fintrack_new schema.
 */
public class InMemoryDataStore {

    private static final InMemoryDataStore INSTANCE = new InMemoryDataStore();

    // In-memory tables
    final Map<String, User> usersById = new ConcurrentHashMap<>();
    final Map<String, Account> accountsByUserId = new ConcurrentHashMap<>();
    final Map<String, Account> accountsById = new ConcurrentHashMap<>();
    final Map<String, Account> accountsByNumber = new ConcurrentHashMap<>();
    final List<Transaction> transactions = new CopyOnWriteArrayList<>();
    final List<Contact> contacts = new CopyOnWriteArrayList<>();
    final List<ChatMessage> chatMessages = new CopyOnWriteArrayList<>();
    final List<Budget> budgets = new CopyOnWriteArrayList<>();
    final List<SpendingLimit> spendingLimits = new CopyOnWriteArrayList<>();
    final List<SpendingAlert> spendingAlerts = new CopyOnWriteArrayList<>();
    final Map<String, AuthSession> authSessionsById = new ConcurrentHashMap<>();
    final List<PaymentRequest> paymentRequests = new CopyOnWriteArrayList<>();
    final List<SecurityEvent> securityEvents = new CopyOnWriteArrayList<>();
    final Map<String, VerificationGrant> verificationGrantsById = new ConcurrentHashMap<>();
    final Map<String, fintrack.model.SecurityState> securityStatesByUserId = new ConcurrentHashMap<>();

    // DAO instances
    private final UserDao userDao = new InMemoryUserDao(this);
    private final AccountDao accountDao = new InMemoryAccountDao(this);
    private final TransactionDao transactionDao = new InMemoryTransactionDao(this);
    private final ContactDao contactDao = new InMemoryContactDao(this);
    private final ChatDao chatDao = new InMemoryChatDao(this);
    private final BudgetDao budgetDao = new InMemoryBudgetDao(this);
    private final SpendingLimitDao spendingLimitDao = new InMemorySpendingLimitDao(this);
    private final SessionDao sessionDao = new InMemorySessionDao(this);
    private final PaymentRequestDao paymentRequestDao = new InMemoryPaymentRequestDao(this);
    private final SecurityEventDao securityEventDao = new InMemorySecurityEventDao(this);
    private final VerificationGrantDao verificationGrantDao = new InMemoryVerificationGrantDao(this);
    private final SecurityStateDao securityStateDao = new InMemorySecurityStateDao(this);

    private InMemoryDataStore() {
        seedInitialData();
    }

    public static InMemoryDataStore getInstance() {
        return INSTANCE;
    }

    public UserDao getUserDao() {
        return userDao;
    }

    public AccountDao getAccountDao() {
        return accountDao;
    }

    public TransactionDao getTransactionDao() {
        return transactionDao;
    }

    public ContactDao getContactDao() {
        return contactDao;
    }

    public ChatDao getChatDao() {
        return chatDao;
    }

    public BudgetDao getBudgetDao() {
        return budgetDao;
    }

    public SpendingLimitDao getSpendingLimitDao() {
        return spendingLimitDao;
    }

    public SessionDao getSessionDao() {
        return sessionDao;
    }

    public PaymentRequestDao getPaymentRequestDao() {
        return paymentRequestDao;
    }

    public SecurityEventDao getSecurityEventDao() {
        return securityEventDao;
    }

    public VerificationGrantDao getVerificationGrantDao() {
        return verificationGrantDao;
    }

    public SecurityStateDao getSecurityStateDao() {
        return securityStateDao;
    }

    // --- SEED INITIAL DEMO DATA ---
    private void seedInitialData() {
        LocalDateTime now = LocalDateTime.now();

        // 1. Users
        String saltAlex = generateSalt();
        String hashAlex = hashPassword("password123", saltAlex);
        User userAlex = new User("user-alex", "Alex Morgan", "alex@fintrack.com", "9876543210",
                "alex@fintrack", hashAlex, saltAlex.getBytes(StandardCharsets.UTF_8), "SHA-256", 1, "ACTIVE", null,
                now.minusMonths(3));

        String saltPriya = generateSalt();
        String hashPriya = hashPassword("password123", saltPriya);
        User userPriya = new User("user-priya", "Priya Sharma", "priya@fintrack.com", "9876543211",
                "priya@fintrack", hashPriya, saltPriya.getBytes(StandardCharsets.UTF_8), "SHA-256", 1, "ACTIVE", null,
                now.minusMonths(2));

        String saltRahul = generateSalt();
        String hashRahul = hashPassword("password123", saltRahul);
        User userRahul = new User("user-rahul", "Rahul Verma", "rahul@fintrack.com", "9876543212",
                "rahul@fintrack", hashRahul, saltRahul.getBytes(StandardCharsets.UTF_8), "SHA-256", 1, "ACTIVE", null,
                now.minusMonths(2));

        String saltAnanya = generateSalt();
        String hashAnanya = hashPassword("password123", saltAnanya);
        User userAnanya = new User("user-ananya", "Ananya Patel", "ananya@fintrack.com", "9876543213",
                "ananya@fintrack", hashAnanya, saltAnanya.getBytes(StandardCharsets.UTF_8), "SHA-256", 1, "ACTIVE",
                null, now.minusMonths(1));

        userDao.save(userAlex);
        userDao.save(userPriya);
        userDao.save(userRahul);
        userDao.save(userAnanya);

        // 2. Accounts (0..1 relationship with users)
        Account accAlex = new Account("acc-alex", "user-alex", "FT-10001", new BigDecimal("25000.00"), "INR",
                now.minusMonths(3));
        Account accPriya = new Account("acc-priya", "user-priya", "FT-10002", new BigDecimal("12000.00"), "INR",
                now.minusMonths(2));
        Account accRahul = new Account("acc-rahul", "user-rahul", "FT-10003", new BigDecimal("8500.00"), "INR",
                now.minusMonths(2));
        Account accAnanya = new Account("acc-ananya", "user-ananya", "FT-10004", new BigDecimal("15200.00"), "INR",
                now.minusMonths(1));

        accountDao.save(accAlex);
        accountDao.save(accPriya);
        accountDao.save(accRahul);
        accountDao.save(accAnanya);

        // 3. Contacts for Alex
        contacts.add(new Contact("c-1", "user-alex", "user-priya", "Priya Sharma", "9876543211", "priya@fintrack",
                "#6C5CE7"));
        contacts.add(new Contact("c-2", "user-alex", "user-rahul", "Rahul Verma", "9876543212", "rahul@fintrack",
                "#00B894"));
        contacts.add(new Contact("c-3", "user-alex", "user-ananya", "Ananya Patel", "9876543213", "ananya@fintrack",
                "#FF7675"));

        // 4. Spending Limits for Alex (Linked to acc-alex)
        spendingLimits.add(new SpendingLimit("lim-1", "acc-alex", "user-alex", SpendingLimitType.DAILY,
                new BigDecimal("2500.00"), now));
        spendingLimits.add(new SpendingLimit("lim-2", "acc-alex", "user-alex", SpendingLimitType.WEEKLY,
                new BigDecimal("10000.00"), now));
        spendingLimits.add(new SpendingLimit("lim-3", "acc-alex", "user-alex", SpendingLimitType.MONTHLY,
                new BigDecimal("30000.00"), now));

        // 5. Budgets for Alex (Current Period: "2026-11")
        budgets.add(new Budget("b-1", "user-alex", TransactionCategory.FOOD, new BigDecimal("8000.00"), "2026-11"));
        budgets.add(new Budget("b-2", "user-alex", TransactionCategory.SHOPPING, new BigDecimal("6000.00"), "2026-11"));
        budgets.add(
                new Budget("b-3", "user-alex", TransactionCategory.TRANSPORT, new BigDecimal("3000.00"), "2026-11"));
        budgets.add(new Budget("b-4", "user-alex", TransactionCategory.BILLS, new BigDecimal("5000.00"), "2026-11"));
        budgets.add(new Budget("b-5", "user-alex", TransactionCategory.ENTERTAINMENT, new BigDecimal("4000.00"),
                "2026-11"));

        // 6. Historical Transactions for Alex (with sender/receiver account references)
        // 6.1. Consumption Expenses (sender_account_id = acc-alex, receiver_account_id
        // = null)
        Transaction t1 = new Transaction("tx-1", "FTX98101", "user-alex", "merchant-food", "Alex Morgan",
                "Starbucks Coffee",
                new BigDecimal("450.00"), TransactionType.EXPENSE, TransactionCategory.FOOD, now.minusHours(3),
                "Caramel Macchiato & Croissant", "SUCCESS", "idemp-1");
        t1.setSenderAccountId("acc-alex");
        transactions.add(t1);

        Transaction t2 = new Transaction("tx-2", "FTX98102", "user-alex", "merchant-retail", "Alex Morgan",
                "Amazon Shopping",
                new BigDecimal("1850.00"), TransactionType.EXPENSE, TransactionCategory.SHOPPING,
                now.minusDays(1).minusHours(2), "Wireless Earbuds", "SUCCESS", "idemp-2");
        t2.setSenderAccountId("acc-alex");
        transactions.add(t2);

        Transaction t3 = new Transaction("tx-3", "FTX98103", "user-alex", "merchant-ride", "Alex Morgan", "Uber Rides",
                new BigDecimal("320.00"), TransactionType.EXPENSE, TransactionCategory.TRANSPORT, now.minusDays(2),
                "Cab to Office", "SUCCESS", "idemp-3");
        t3.setSenderAccountId("acc-alex");
        transactions.add(t3);

        Transaction t4 = new Transaction("tx-4", "FTX98104", "user-alex", "merchant-utility", "Alex Morgan",
                "Electricity Board",
                new BigDecimal("1450.00"), TransactionType.EXPENSE, TransactionCategory.BILLS, now.minusDays(3),
                "Monthly Power Bill", "SUCCESS", "idemp-4");
        t4.setSenderAccountId("acc-alex");
        transactions.add(t4);

        Transaction t5 = new Transaction("tx-5", "FTX98105", "user-alex", "merchant-cinema", "Alex Morgan",
                "PVR Cinemas",
                new BigDecimal("680.00"), TransactionType.EXPENSE, TransactionCategory.ENTERTAINMENT, now.minusDays(4),
                "Weekend Movie Tickets", "SUCCESS", "idemp-5");
        t5.setSenderAccountId("acc-alex");
        transactions.add(t5);

        // 6.2. Peer Transfers (sender_account_id = acc-alex, receiver_account_id =
        // acc-priya)
        Transaction t6 = new Transaction("tx-6", "FTX98106", "user-alex", "user-priya", "Alex Morgan", "Priya Sharma",
                new BigDecimal("500.00"), TransactionType.TRANSFER, TransactionCategory.TRANSFER, now.minusDays(1),
                "Dinner split share", "SUCCESS", "idemp-6");
        t6.setSenderAccountId("acc-alex");
        t6.setReceiverAccountId("acc-priya");
        transactions.add(t6);

        // 6.3. Received Money (sender_account_id = acc-rahul, receiver_account_id =
        // acc-alex)
        Transaction t7 = new Transaction("tx-7", "FTX98107", "user-rahul", "user-alex", "Rahul Verma", "Alex Morgan",
                new BigDecimal("1200.00"), TransactionType.RECEIVED, TransactionCategory.TRANSFER,
                now.minusDays(2).minusHours(4), "Project lunch reimbursement", "SUCCESS", "idemp-7");
        t7.setSenderAccountId("acc-rahul");
        t7.setReceiverAccountId("acc-alex");
        transactions.add(t7);

        // 6.4. Wallet Deposit (sender_account_id = null, receiver_account_id =
        // acc-alex)
        Transaction t8 = new Transaction("tx-8", "FTX98108", "bank-hdfc", "user-alex", "HDFC Bank", "Alex Morgan",
                new BigDecimal("10000.00"), TransactionType.DEPOSIT, TransactionCategory.DEPOSIT, now.minusDays(5),
                "Monthly Salary Transfer", "SUCCESS", "idemp-8");
        t8.setReceiverAccountId("acc-alex");
        transactions.add(t8);

        // 7. Chat messages
        chatMessages.add(new ChatMessage("msg-1", "user-priya", "user-alex",
                "Hey Alex! Can you please send ₹500 for last night's dinner?",
                now.minusDays(1).minusHours(1), true, new BigDecimal("500.00"), "PAID", "FTX98106"));
        chatMessages.add(new ChatMessage("msg-2", "user-alex", "user-priya", "Done! Paid via FinTrack.",
                now.minusDays(1), false, null, null, null));
        chatMessages.add(new ChatMessage("msg-3", "user-rahul", "user-alex",
                "Hi Alex, please settle ₹350 for the shared cab booking.",
                now.minusHours(1), true, new BigDecimal("350.00"), "PENDING", null));

        // 8. Auth Sessions
        authSessionsById.put("sess-alex-1", new AuthSession("sess-alex-1", "user-alex",
                "token-hash-alex-desktop-demo", "FinTrack Desktop Client (Windows)",
                now.minusHours(2), now, now.plusHours(8), null));

        // 9. Payment Requests
        paymentRequests.add(new PaymentRequest("req-1", "acc-rahul", "acc-alex",
                new BigDecimal("350.00"), "PENDING", null, now.plusDays(7), now.minusHours(1)));

        // 10. Security Events
        securityEvents.add(new SecurityEvent("evt-1", "user-alex", "sess-alex-1", null,
                "USER_LOGIN", "SUCCESS", "CREDENTIALS_VALIDATED",
                "{\"client\":\"FinTrack Swing UI 2.0\",\"ip\":\"127.0.0.1\"}", now.minusHours(2)));
    }

    public static String generateSalt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    public static String hashPassword(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt.getBytes(StandardCharsets.UTF_8));
            byte[] hashedPassword = md.digest(password.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashedPassword);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    // --- INDIVIDUAL IN-MEMORY DAO IMPLEMENTATIONS ---

    private static class InMemoryUserDao implements UserDao {
        private final InMemoryDataStore ds;

        InMemoryUserDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public Optional<User> findById(String userId) {
            return Optional.ofNullable(ds.usersById.get(userId));
        }

        @Override
        public Optional<User> findByEmail(String email) {
            if (email == null)
                return Optional.empty();
            return ds.usersById.values().stream()
                    .filter(u -> u.getEmail() != null && u.getEmail().equalsIgnoreCase(email.trim()))
                    .findFirst();
        }

        @Override
        public Optional<User> findByPaymentId(String paymentId) {
            if (paymentId == null)
                return Optional.empty();
            return ds.usersById.values().stream()
                    .filter(u -> u.getPaymentId() != null && u.getPaymentId().equalsIgnoreCase(paymentId.trim()))
                    .findFirst();
        }

        @Override
        public Optional<User> findByMobileNumber(String mobileNumber) {
            if (mobileNumber == null)
                return Optional.empty();
            return ds.usersById.values().stream()
                    .filter(u -> u.getMobileNumber() != null && u.getMobileNumber().equals(mobileNumber.trim()))
                    .findFirst();
        }

        @Override
        public List<User> findAll() {
            return new ArrayList<>(ds.usersById.values());
        }

        @Override
        public void save(User user) {
            ds.usersById.put(user.getUserId(), user);
        }

        @Override
        public void update(User user) {
            ds.usersById.put(user.getUserId(), user);
        }
    }

    private static class InMemoryAccountDao implements AccountDao {
        private final InMemoryDataStore ds;

        InMemoryAccountDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public Optional<Account> findByUserId(String userId) {
            return Optional.ofNullable(ds.accountsByUserId.get(userId));
        }

        @Override
        public Optional<Account> findByAccountId(String accountId) {
            return Optional.ofNullable(ds.accountsById.get(accountId));
        }

        @Override
        public Optional<Account> findByAccountNumber(String accountNumber) {
            if (accountNumber == null)
                return Optional.empty();
            return Optional.ofNullable(ds.accountsByNumber.get(accountNumber));
        }

        @Override
        public void save(Account account) {
            ds.accountsByUserId.put(account.getUserId(), account);
            ds.accountsById.put(account.getAccountId(), account);
            ds.accountsByNumber.put(account.getAccountNumber(), account);
        }

        @Override
        public void update(Account account) {
            ds.accountsByUserId.put(account.getUserId(), account);
            ds.accountsById.put(account.getAccountId(), account);
            ds.accountsByNumber.put(account.getAccountNumber(), account);
        }
    }

    private static class InMemoryTransactionDao implements TransactionDao {
        private final InMemoryDataStore ds;

        InMemoryTransactionDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public void save(Transaction transaction) {
            ds.transactions.add(0, transaction);
        }

        @Override
        public Optional<Transaction> findById(String transactionId) {
            return ds.transactions.stream().filter(t -> t.getTransactionId().equals(transactionId)).findFirst();
        }

        @Override
        public Optional<Transaction> findByReferenceNumber(String referenceNumber) {
            return ds.transactions.stream().filter(t -> t.getReferenceNumber().equalsIgnoreCase(referenceNumber))
                    .findFirst();
        }

        @Override
        public Optional<Transaction> findByIdempotencyKey(String key) {
            if (key == null)
                return Optional.empty();
            return ds.transactions.stream().filter(t -> key.equals(t.getIdempotencyKey())).findFirst();
        }

        @Override
        public List<Transaction> findByUserId(String userId) {
            return ds.transactions.stream()
                    .filter(t -> Objects.equals(userId, t.getSenderUserId())
                            || Objects.equals(userId, t.getReceiverUserId()))
                    .collect(Collectors.toList());
        }

        @Override
        public List<Transaction> findByAccountId(String accountId) {
            if (accountId == null)
                return Collections.emptyList();
            return ds.transactions.stream()
                    .filter(t -> (t.getSenderAccountId() != null && t.getSenderAccountId().equals(accountId)) ||
                            (t.getReceiverAccountId() != null && t.getReceiverAccountId().equals(accountId)))
                    .collect(Collectors.toList());
        }

        @Override
        public List<Transaction> findBySenderAccountId(String senderAccountId) {
            if (senderAccountId == null)
                return Collections.emptyList();
            return ds.transactions.stream()
                    .filter(t -> t.getSenderAccountId() != null && t.getSenderAccountId().equals(senderAccountId))
                    .collect(Collectors.toList());
        }

        @Override
        public List<Transaction> findByReceiverAccountId(String receiverAccountId) {
            if (receiverAccountId == null)
                return Collections.emptyList();
            return ds.transactions.stream()
                    .filter(t -> t.getReceiverAccountId() != null && t.getReceiverAccountId().equals(receiverAccountId))
                    .collect(Collectors.toList());
        }

        @Override
        public List<Transaction> findAll() {
            return new ArrayList<>(ds.transactions);
        }
    }

    private static class InMemoryContactDao implements ContactDao {
        private final InMemoryDataStore ds;

        InMemoryContactDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public List<Contact> findByOwnerUserId(String ownerUserId) {
            return ds.contacts.stream()
                    .filter(c -> c.getOwnerUserId().equals(ownerUserId))
                    .collect(Collectors.toList());
        }

        @Override
        public Optional<Contact> findById(String contactId) {
            return ds.contacts.stream().filter(c -> c.getContactId().equals(contactId)).findFirst();
        }

        @Override
        public void save(Contact contact) {
            ds.contacts.add(contact);
        }

        @Override
        public void delete(String contactId) {
            ds.contacts.removeIf(c -> c.getContactId().equals(contactId));
        }
    }

    private static class InMemoryChatDao implements ChatDao {
        private final InMemoryDataStore ds;

        InMemoryChatDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public void save(ChatMessage message) {
            ds.chatMessages.add(message);
        }

        @Override
        public List<ChatMessage> findConversation(String userA, String userB) {
            return ds.chatMessages.stream()
                    .filter(m -> (m.getSenderUserId().equals(userA) && m.getReceiverUserId().equals(userB)) ||
                            (m.getSenderUserId().equals(userB) && m.getReceiverUserId().equals(userA)))
                    .sorted(Comparator.comparing(ChatMessage::getTimestamp))
                    .collect(Collectors.toList());
        }

        @Override
        public Optional<ChatMessage> findById(String messageId) {
            return ds.chatMessages.stream().filter(m -> m.getMessageId().equals(messageId)).findFirst();
        }

        @Override
        public void update(ChatMessage message) {
            for (int i = 0; i < ds.chatMessages.size(); i++) {
                if (ds.chatMessages.get(i).getMessageId().equals(message.getMessageId())) {
                    ds.chatMessages.set(i, message);
                    break;
                }
            }
        }
    }

    private static class InMemoryBudgetDao implements BudgetDao {
        private final InMemoryDataStore ds;

        InMemoryBudgetDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public List<Budget> findByUserIdAndPeriod(String userId, String period) {
            return ds.budgets.stream()
                    .filter(b -> b.getUserId().equals(userId) && b.getPeriod().equals(period))
                    .collect(Collectors.toList());
        }

        @Override
        public Optional<Budget> findByUserIdCategoryAndPeriod(String userId, TransactionCategory category,
                String period) {
            return ds.budgets.stream()
                    .filter(b -> b.getUserId().equals(userId) && b.getCategory() == category
                            && b.getPeriod().equals(period))
                    .findFirst();
        }

        @Override
        public void save(Budget budget) {
            ds.budgets.add(budget);
        }

        @Override
        public void update(Budget budget) {
            for (int i = 0; i < ds.budgets.size(); i++) {
                if (ds.budgets.get(i).getBudgetId().equals(budget.getBudgetId())) {
                    ds.budgets.set(i, budget);
                    break;
                }
            }
        }
    }

    private static class InMemorySpendingLimitDao implements SpendingLimitDao {
        private final InMemoryDataStore ds;

        InMemorySpendingLimitDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public Optional<SpendingLimit> findById(String limitId) {
            if (limitId == null)
                return Optional.empty();
            return ds.spendingLimits.stream().filter(l -> limitId.equals(l.getLimitId())).findFirst();
        }

        @Override
        public List<SpendingLimit> findByAccountId(String accountId) {
            if (accountId == null)
                return Collections.emptyList();
            return ds.spendingLimits.stream()
                    .filter(l -> accountId.equals(l.getAccountId()))
                    .collect(Collectors.toList());
        }

        @Override
        public Optional<SpendingLimit> findByAccountIdAndType(String accountId, SpendingLimitType type) {
            if (accountId == null)
                return Optional.empty();
            return ds.spendingLimits.stream()
                    .filter(l -> accountId.equals(l.getAccountId()) && l.getLimitType() == type)
                    .findFirst();
        }

        @Override
        public List<SpendingLimit> findByUserId(String userId) {
            return ds.spendingLimits.stream()
                    .filter(l -> l.getUserId() != null && l.getUserId().equals(userId))
                    .collect(Collectors.toList());
        }

        @Override
        public Optional<SpendingLimit> findByUserIdAndType(String userId, SpendingLimitType type) {
            return ds.spendingLimits.stream()
                    .filter(l -> l.getUserId() != null && l.getUserId().equals(userId) && l.getLimitType() == type)
                    .findFirst();
        }

        @Override
        public void save(SpendingLimit limit) {
            ds.spendingLimits.add(limit);
        }

        @Override
        public void update(SpendingLimit limit) {
            for (int i = 0; i < ds.spendingLimits.size(); i++) {
                if (ds.spendingLimits.get(i).getLimitId().equals(limit.getLimitId())) {
                    ds.spendingLimits.set(i, limit);
                    break;
                }
            }
        }

        @Override
        public boolean deleteByAccountIdAndType(String accountId, SpendingLimitType type) {
            if (accountId == null || type == null)
                return false;
            return ds.spendingLimits.removeIf(l -> accountId.equals(l.getAccountId()) && l.getLimitType() == type);
        }

        @Override
        public void saveAlert(SpendingAlert alert) {
            ds.spendingAlerts.add(0, alert);
        }

        @Override
        public List<SpendingAlert> findAlertsByUserId(String userId) {
            return ds.spendingAlerts.stream()
                    .filter(a -> a.getUserId().equals(userId))
                    .collect(Collectors.toList());
        }

        @Override
        public boolean hasAlertBeenIssued(String userId, SpendingLimitType type, int thresholdPercent,
                String periodIdentifier) {
            return ds.spendingAlerts.stream().anyMatch(a -> a.getUserId().equals(userId) &&
                    a.getLimitType() == type &&
                    a.getThresholdPercent() == thresholdPercent &&
                    a.getPeriodIdentifier().equals(periodIdentifier));
        }
    }

    private static class InMemorySessionDao implements SessionDao {
        private final InMemoryDataStore ds;

        InMemorySessionDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public void save(AuthSession session) {
            ds.authSessionsById.put(session.getSessionId(), session);
        }

        @Override
        public Optional<AuthSession> findById(String sessionId) {
            if (sessionId == null)
                return Optional.empty();
            return Optional.ofNullable(ds.authSessionsById.get(sessionId));
        }

        @Override
        public Optional<AuthSession> findByTokenHash(String tokenHash) {
            if (tokenHash == null)
                return Optional.empty();
            return ds.authSessionsById.values().stream()
                    .filter(s -> tokenHash.equals(s.getSessionTokenHash()))
                    .findFirst();
        }

        @Override
        public List<AuthSession> findByUserId(String userId) {
            if (userId == null)
                return Collections.emptyList();
            return ds.authSessionsById.values().stream()
                    .filter(s -> userId.equals(s.getUserId()))
                    .collect(Collectors.toList());
        }

        @Override
        public void update(AuthSession session) {
            ds.authSessionsById.put(session.getSessionId(), session);
        }

        @Override
        public void revoke(String sessionId) {
            AuthSession s = ds.authSessionsById.get(sessionId);
            if (s != null) {
                s.revoke();
            }
        }
    }

    private static class InMemoryPaymentRequestDao implements PaymentRequestDao {
        private final InMemoryDataStore ds;

        InMemoryPaymentRequestDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public void save(PaymentRequest request) {
            ds.paymentRequests.add(0, request);
        }

        @Override
        public Optional<PaymentRequest> findById(String requestId) {
            if (requestId == null)
                return Optional.empty();
            return ds.paymentRequests.stream().filter(r -> requestId.equals(r.getRequestId())).findFirst();
        }

        @Override
        public List<PaymentRequest> findByRequesterAccountId(String requesterAccountId) {
            if (requesterAccountId == null)
                return Collections.emptyList();
            return ds.paymentRequests.stream()
                    .filter(r -> requesterAccountId.equals(r.getRequesterAccountId()))
                    .collect(Collectors.toList());
        }

        @Override
        public List<PaymentRequest> findByPayerAccountId(String payerAccountId) {
            if (payerAccountId == null)
                return Collections.emptyList();
            return ds.paymentRequests.stream()
                    .filter(r -> payerAccountId.equals(r.getPayerAccountId()))
                    .collect(Collectors.toList());
        }

        @Override
        public List<PaymentRequest> findByAccountId(String accountId) {
            if (accountId == null)
                return Collections.emptyList();
            return ds.paymentRequests.stream()
                    .filter(r -> accountId.equals(r.getRequesterAccountId()) || accountId.equals(r.getPayerAccountId()))
                    .collect(Collectors.toList());
        }

        @Override
        public void update(PaymentRequest request) {
            for (int i = 0; i < ds.paymentRequests.size(); i++) {
                if (ds.paymentRequests.get(i).getRequestId().equals(request.getRequestId())) {
                    ds.paymentRequests.set(i, request);
                    break;
                }
            }
        }
    }

    private static class InMemorySecurityEventDao implements SecurityEventDao {
        private final InMemoryDataStore ds;

        InMemorySecurityEventDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public void save(SecurityEvent event) {
            ds.securityEvents.add(0, event);
        }

        @Override
        public Optional<SecurityEvent> findById(String eventId) {
            if (eventId == null)
                return Optional.empty();
            return ds.securityEvents.stream().filter(e -> eventId.equals(e.getEventId())).findFirst();
        }

        @Override
        public List<SecurityEvent> findByUserId(String userId) {
            if (userId == null)
                return Collections.emptyList();
            return ds.securityEvents.stream()
                    .filter(e -> userId.equals(e.getUserId()))
                    .collect(Collectors.toList());
        }

        @Override
        public List<SecurityEvent> findAll() {
            return new ArrayList<>(ds.securityEvents);
        }
    }

    private static class InMemoryVerificationGrantDao implements VerificationGrantDao {
        private final InMemoryDataStore ds;

        InMemoryVerificationGrantDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public void save(VerificationGrant grant) {
            ds.verificationGrantsById.put(grant.getGrantId(), grant);
        }

        @Override
        public Optional<VerificationGrant> findById(String grantId) {
            if (grantId == null)
                return Optional.empty();
            return Optional.ofNullable(ds.verificationGrantsById.get(grantId));
        }

        @Override
        public Optional<VerificationGrant> findByTokenHash(String tokenHash) {
            if (tokenHash == null)
                return Optional.empty();
            return ds.verificationGrantsById.values().stream()
                    .filter(g -> tokenHash.equals(g.getGrantTokenHash()))
                    .findFirst();
        }

        @Override
        public void markConsumed(String grantId) {
            VerificationGrant g = ds.verificationGrantsById.get(grantId);
            if (g != null) {
                g.markConsumed();
            }
        }

        @Override
        public synchronized boolean consumeGrant(String grantId, String userId, String sessionId, String actionType,
                String recipientAccountId, String paymentRequestId,
                BigDecimal amount, String resourceReference) {
            if (grantId == null)
                return false;
            VerificationGrant g = ds.verificationGrantsById.get(grantId);
            if (g == null)
                return false;
            if (g.getConsumedAt() != null)
                return false;
            if (g.getExpiresAt() != null && LocalDateTime.now().isAfter(g.getExpiresAt()))
                return false;
            if (!java.util.Objects.equals(userId, g.getUserId()))
                return false;
            if (!java.util.Objects.equals(sessionId, g.getSessionId()))
                return false;
            if (!java.util.Objects.equals(actionType, g.getActionType()))
                return false;
            if (!java.util.Objects.equals(recipientAccountId, g.getRecipientAccountId()))
                return false;
            if (!java.util.Objects.equals(paymentRequestId, g.getPaymentRequestId()))
                return false;
            if (amount != null && g.getAmount() != null) {
                if (amount.compareTo(g.getAmount()) != 0)
                    return false;
            } else if (!java.util.Objects.equals(amount, g.getAmount())) {
                return false;
            }
            if (!java.util.Objects.equals(resourceReference, g.getResourceReference()))
                return false;

            g.markConsumed();
            return true;
        }
    }

    private static class InMemorySecurityStateDao implements SecurityStateDao {
        private final InMemoryDataStore ds;

        InMemorySecurityStateDao(InMemoryDataStore ds) {
            this.ds = ds;
        }

        @Override
        public synchronized Optional<fintrack.model.SecurityState> findByUserId(String userId) {
            if (userId == null)
                return Optional.empty();
            return Optional.ofNullable(ds.securityStatesByUserId.get(userId));
        }

        @Override
        public synchronized void recordFailedAttempt(String userId) {
            if (userId == null)
                return;
            fintrack.model.SecurityState state = ds.securityStatesByUserId.computeIfAbsent(userId,
                    fintrack.model.SecurityState::new);
            int attempts = state.getFailedAttempts() + 1;
            state.setFailedAttempts(attempts);
            state.setLastFailedAttempt(LocalDateTime.now());
            if (attempts >= 3) {
                state.setLockedUntil(LocalDateTime.now().plusMinutes(5));
            }
            state.setUpdatedAt(LocalDateTime.now());
        }

        @Override
        public synchronized void resetFailedAttempts(String userId) {
            if (userId == null)
                return;
            fintrack.model.SecurityState state = ds.securityStatesByUserId.computeIfAbsent(userId,
                    fintrack.model.SecurityState::new);
            state.setFailedAttempts(0);
            state.setLockedUntil(null);
            state.setLastSuccessfulAuth(LocalDateTime.now());
            state.setUpdatedAt(LocalDateTime.now());
        }

        @Override
        public synchronized void unlockUser(String userId) {
            if (userId == null)
                return;
            fintrack.model.SecurityState state = ds.securityStatesByUserId.get(userId);
            if (state != null) {
                state.setFailedAttempts(0);
                state.setLockedUntil(null);
                state.setUpdatedAt(LocalDateTime.now());
            }
        }

        @Override
        public synchronized void update(fintrack.model.SecurityState state) {
            if (state != null && state.getUserId() != null) {
                ds.securityStatesByUserId.put(state.getUserId(), state);
            }
        }
    }
}
