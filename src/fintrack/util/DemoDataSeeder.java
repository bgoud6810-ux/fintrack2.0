package fintrack.util;

import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcBudgetDao;
import fintrack.dao.jdbc.JdbcSecurityStateDao;
import fintrack.dao.jdbc.JdbcSpendingLimitDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.dao.jdbc.JdbcUtils;
import fintrack.model.Account;
import fintrack.model.Budget;
import fintrack.model.SecurityEvent;
import fintrack.model.SpendingAlert;
import fintrack.model.SpendingLimit;
import fintrack.model.SpendingLimitType;
import fintrack.model.TransactionCategory;
import fintrack.model.TransactionType;
import fintrack.model.User;
import fintrack.service.AuthService;
import fintrack.service.RegistrationService;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Scanner;
import java.util.Set;

/**
 * Repeatable, concurrency-safe demo database seeder for FinTrack (25 fictional members).
 *
 * <p>Uses {@link RegistrationService} (PBKDF2-HMAC-SHA256, 600,000 iterations) to provision
 * members/accounts, and atomic SQL transactions ({@code SELECT ... FOR UPDATE}) with
 * deterministic {@code idempotency_key} guards ({@code demo25-...}) so re-running never
 * creates duplicate records or corrupts balances.</p>
 *
 * <p>CLI modes:</p>
 * <ul>
 *   <li>{@code --seed} (default): Seeds missing demo members, transactions, transfers,
 *       budgets, spending limits/alerts, contacts, chat messages, and payment requests,
 *       then verifies balance reconciliation.</li>
 *   <li>{@code --verify}: Runs strict post-seed integrity & authentication verification.</li>
 *   <li>{@code --reset --confirm-demo-reset}: Removes ONLY records belonging to
 *       {@code @demo.fintrack.in} users without disturbing real user accounts.</li>
 * </ul>
 */
public final class DemoDataSeeder {

    public static final String DEMO_EMAIL_DOMAIN = "@demo.fintrack.in";
    public static final String DEMO_PASSWORD = "FinTrack@2026";
    public static final String DEMO_IDEMPOTENCY_PREFIX = "demo25-";
    public static final String DEMO_CHAT_MARKER = "[Demo25]";

    private static final String[] AVATAR_COLORS = {
        "#087F5B", "#3B82F6", "#6C5CE7", "#E84393", "#D97706", "#0D9488"
    };

    public record DemoMemberSpec(int index, String fullName, String email, String phone, BigDecimal openingAmount) {
    }

    public record PlannedTransaction(
            String idempotencyKey,
            int senderIndex,      // -1 for DEPOSIT
            int receiverIndex,    // -1 for EXPENSE / WITHDRAWAL
            TransactionType type,
            TransactionCategory expectedCategory,
            BigDecimal amount,
            String status,
            String description,
            LocalDateTime timestamp
    ) {
        public boolean isTransfer() {
            return type == TransactionType.TRANSFER;
        }
    }

    public record PlannedBudget(int memberIndex, TransactionCategory category, BigDecimal allocatedAmount, String period) {
    }

    public record PlannedLimit(int memberIndex, SpendingLimitType type, BigDecimal limitAmount) {
    }

    public record PlannedPaymentRequest(
            int requesterIndex,
            int payerIndex,
            BigDecimal amount,
            String status,
            int expiresOffsetDays,
            String settledTransferKey
    ) {
    }

    public record PlannedChat(
            int senderIndex,
            int receiverIndex,
            String messageText,
            boolean isPaymentRequest,
            BigDecimal requestAmount,
            String requestStatus,
            String settledTransferKey,
            int daysAgo
    ) {
    }

    public static final class DemoDatasetPlan {
        public final List<DemoMemberSpec> members;
        public final List<PlannedTransaction> transactions;
        public final List<PlannedBudget> budgets;
        public final List<PlannedLimit> limits;
        public final List<int[]> contactPairs;
        public final List<PlannedPaymentRequest> paymentRequests;
        public final List<PlannedChat> chats;
        public final BigDecimal[] expectedBalances;
        public final int totalTransfersCount;

        DemoDatasetPlan(
                List<DemoMemberSpec> members,
                List<PlannedTransaction> transactions,
                List<PlannedBudget> budgets,
                List<PlannedLimit> limits,
                List<int[]> contactPairs,
                List<PlannedPaymentRequest> paymentRequests,
                List<PlannedChat> chats,
                BigDecimal[] expectedBalances,
                int totalTransfersCount
        ) {
            this.members = Collections.unmodifiableList(members);
            this.transactions = Collections.unmodifiableList(transactions);
            this.budgets = Collections.unmodifiableList(budgets);
            this.limits = Collections.unmodifiableList(limits);
            this.contactPairs = Collections.unmodifiableList(contactPairs);
            this.paymentRequests = Collections.unmodifiableList(paymentRequests);
            this.chats = Collections.unmodifiableList(chats);
            this.expectedBalances = expectedBalances;
            this.totalTransfersCount = totalTransfersCount;
        }
    }

    public static final class SeedSummary {
        public int membersCreated;
        public int membersExisting;
        public int transactionsInserted;
        public int transactionsSkipped;
        public int transfersInserted;
        public int budgetsUpserted;
        public int limitsUpserted;
        public int alertsCreated;
        public int contactsInserted;
        public int chatMessagesInserted;
        public int paymentRequestsInserted;
    }

    public static final class VerificationReport {
        public int demoUsersFound;
        public int demoAccountsFound;
        public int distinctBalances;
        public int totalDemoTransactions;
        public int totalDemoTransfers;
        public int totalDemoBudgets;
        public int totalDemoLimits;
        public int totalDemoAlerts;
        public int totalDemoContacts;
        public int totalDemoChats;
        public int totalDemoRequests;
        public int nonDemoUsersCount;
        public boolean allBalancesReconciled;
        public boolean sampleLoginsVerified;
        public final List<String> errors = new ArrayList<>();
    }

    private record AccountBinding(int index, long userId, long accountId, String accountNumber, String fullName, String email) {
    }

    private DemoDataSeeder() {
    }

    public static void main(String[] args) {
        String mode = "seed";
        boolean confirmedReset = false;
        for (String arg : args) {
            if ("--verify".equalsIgnoreCase(arg)) {
                mode = "verify";
            } else if ("--reset".equalsIgnoreCase(arg)) {
                mode = "reset";
            } else if ("--seed".equalsIgnoreCase(arg)) {
                mode = "seed";
            } else if ("--confirm-demo-reset".equalsIgnoreCase(arg)) {
                confirmedReset = true;
            }
        }

        if (!DatabaseConnection.isConfigured()) {
            System.err.println("ERROR: FINTRACK_DB_PASSWORD is not configured.");
            System.err.println("Run seed-demo.bat for masked password input against fintrack_new.");
            System.exit(1);
        }

        try {
            switch (mode) {
                case "verify" -> {
                    VerificationReport report = verifySeededData();
                    printVerificationReport(report);
                    if (!report.errors.isEmpty()) {
                        System.exit(1);
                    }
                }
                case "reset" -> {
                    if (!confirmedReset && !promptResetConfirmation()) {
                        System.out.println("Demo reset cancelled. No data was modified.");
                        System.exit(0);
                    }
                    int deletedUsers = resetDemoDataOnly(true);
                    System.out.println("Safe demo reset complete. Removed " + deletedUsers + " @demo.fintrack.in account(s). Real user records preserved.");
                }
                case "seed" -> {
                    SeedSummary summary = seedAll();
                    printSeedSummary(summary);
                    VerificationReport report = verifySeededData();
                    printVerificationReport(report);
                    if (!report.errors.isEmpty()) {
                        System.exit(1);
                    }
                }
                default -> {
                    System.err.println("Unknown mode: " + mode);
                    System.exit(1);
                }
            }
        } catch (Exception e) {
            DbErrorInfo.log("demo seeder", e);
            System.err.println("DemoDataSeeder failed: " + e.getMessage());
            System.exit(1);
        }
    }

    private static boolean promptResetConfirmation() {
        System.out.println("WARNING: This will delete ONLY @demo.fintrack.in demo users and their demo records.");
        System.out.print("Type 'RESET DEMO' to confirm: ");
        Scanner sc = new Scanner(System.in);
        if (!sc.hasNextLine()) {
            return false;
        }
        return "RESET DEMO".equals(sc.nextLine().trim());
    }

    // ------------------------------------------------------------------
    // Deterministic 25-member dataset specification & ledger planner
    // ------------------------------------------------------------------

    public static List<DemoMemberSpec> memberSpecs() {
        String[] names = {
            "Aarav Sharma",     "Ananya Reddy",     "Rahul Verma",      "Priya Nair",       "Arjun Mehta",
            "Sneha Kapoor",     "Karthik Rao",      "Divya Iyer",       "Rohit Kumar",      "Neha Patel",
            "Aditya Singh",     "Pooja Das",        "Vikram Joshi",     "Kavya Menon",      "Rohan Gupta",
            "Meera Shah",       "Sandeep Rao",      "Ishita Bose",      "Varun Malhotra",   "Nisha Reddy",
            "Akash Jain",       "Tanvi Kulkarni",   "Manish Yadav",     "Aditi Choudhary",  "Sai Krishna"
        };
        BigDecimal[] openingAmounts = {
            bd("18500"), bd("24750"), bd("31200"), bd("42500"), bd("56000"),
            bd("12500"), bd("64800"), bd("29400"), bd("78500"), bd("19750"),
            bd("48200"), bd("36500"), bd("85000"), bd("22300"), bd("61400"),
            bd("15800"), bd("52900"), bd("39100"), bd("92500"), bd("26800"),
            bd("44600"), bd("33900"), bd("71200"), bd("21400"), bd("58300")
        };

        List<DemoMemberSpec> list = new ArrayList<>(25);
        for (int i = 0; i < 25; i++) {
            String slug = names[i].toLowerCase(Locale.ROOT).replace(" ", ".");
            String email = slug + DEMO_EMAIL_DOMAIN;
            String phone = String.format(Locale.ROOT, "91000000%02d", i + 1);
            list.add(new DemoMemberSpec(i, names[i], email, phone, openingAmounts[i]));
        }
        return list;
    }

    public static DemoDatasetPlan buildDatasetPlan(LocalDateTime now) {
        List<DemoMemberSpec> members = memberSpecs();
        List<PlannedTransaction> txs = new ArrayList<>();

        String[] foodDesc = {
            "Swiggy Lunch Order", "Reliance Fresh Groceries", "Cafe Coffee Day Espresso",
            "Zomato Family Dinner", "BigBasket Weekly Groceries", "Biryani House Takeout"
        };
        String[] transportDesc = {
            "Uber Cab Commute", "IndianOil Fuel Refill", "Metro Card Auto Top-Up",
            "IRCTC Weekend Train Travel", "Ola Airport Cab"
        };
        String[] shoppingDesc = {
            "Amazon Home Shopping", "Myntra Casual Apparel", "Flipkart Electronics Deal",
            "Decathlon Sports Gear", "Lifestyle Store Purchase"
        };
        String[] billsDesc = {
            "BESCOM Electricity Bill", "Airtel Fiber Broadband Bill", "Jio Prepaid Mobile Recharge",
            "Monthly Apartment Rent", "Netflix & Spotify Subscriptions"
        };
        String[] eduDesc = {
            "Udemy System Design Course", "Technical Bookstore Purchase", "Online Certification Exam Fee"
        };
        String[] personalDesc = {
            "Apollo Pharmacy Healthcare", "CultFit Gym Wellness", "Dental Clinic Checkup"
        };
        String[] entDesc = {
            "PVR IMAX Movie Tickets", "Live Music Concert Pass", "Bowling & Gaming Lounge"
        };

        // Track monthly category spending per user for realistic budget calibration
        String currentPeriod = YearMonth.from(now).toString();
        List<Map<TransactionCategory, BigDecimal>> currentMonthSpend = new ArrayList<>(25);
        for (int i = 0; i < 25; i++) {
            currentMonthSpend.add(new LinkedHashMap<>());
        }

        // 1. Per-member Opening Deposit, periodic Income, Expenses & Withdrawals
        for (int i = 0; i < 25; i++) {
            DemoMemberSpec m = members.get(i);
            String uTag = String.format(Locale.ROOT, "m%02d", i + 1);

            // Opening balance deposit (Day -58)
            txs.add(new PlannedTransaction(
                    DEMO_IDEMPOTENCY_PREFIX + uTag + "-open",
                    -1, i, TransactionType.DEPOSIT, TransactionCategory.DEPOSIT,
                    m.openingAmount(), "SUCCESS",
                    "Opening Account Deposit", now.minusDays(58).withHour(10).withMinute(15)));

            // Income deposits (Salary / Freelance / Business / Refund / Cash)
            BigDecimal salaryAmt = BigDecimal.valueOf(24000 + (i % 7) * 4500L + (i * 250L));
            txs.add(new PlannedTransaction(
                    DEMO_IDEMPOTENCY_PREFIX + uTag + "-inc1",
                    -1, i, TransactionType.DEPOSIT, TransactionCategory.DEPOSIT,
                    salaryAmt, "SUCCESS",
                    (i % 4 == 0 ? "Business Consulting Income" : "Monthly Salary Credit"),
                    now.minusDays(32).withHour(9).withMinute(30)));

            BigDecimal freelanceAmt = BigDecimal.valueOf(3200 + (i % 5) * 1400L + (i * 110L));
            txs.add(new PlannedTransaction(
                    DEMO_IDEMPOTENCY_PREFIX + uTag + "-inc2",
                    -1, i, TransactionType.DEPOSIT, TransactionCategory.DEPOSIT,
                    freelanceAmt, "SUCCESS",
                    (i % 2 == 0 ? "Freelance Project Payout" : "Merchant Cashback Refund"),
                    now.minusDays(14).withHour(14).withMinute(20)));

            BigDecimal cashDeposit = BigDecimal.valueOf(2500 + (i % 6) * 850L);
            txs.add(new PlannedTransaction(
                    DEMO_IDEMPOTENCY_PREFIX + uTag + "-inc3",
                    -1, i, TransactionType.DEPOSIT, TransactionCategory.DEPOSIT,
                    cashDeposit, "SUCCESS",
                    "ATM Cash Deposit via Branch",
                    now.minusDays(3).withHour(11).withMinute(10)));

            // 15 varied Expenses across days -54 .. 0 (several in current month & past 7 days)
            int[] expDays = {54, 49, 44, 39, 34, 29, 24, 19, 15, 11, 6, 4, 2, 1, 0};
            TransactionCategory[] expCats = {
                TransactionCategory.FOOD,
                TransactionCategory.TRANSPORT,
                TransactionCategory.BILLS,
                TransactionCategory.SHOPPING,
                TransactionCategory.FOOD,
                TransactionCategory.ENTERTAINMENT,
                TransactionCategory.BILLS,
                TransactionCategory.PERSONAL,
                TransactionCategory.EDUCATION,
                TransactionCategory.TRANSPORT,
                TransactionCategory.SHOPPING,
                TransactionCategory.FOOD,      // recent / current month
                TransactionCategory.TRANSPORT, // recent / current month
                TransactionCategory.BILLS,     // recent / current month
                TransactionCategory.SHOPPING   // today / current month
            };

            for (int j = 0; j < expDays.length; j++) {
                TransactionCategory cat = expCats[j];
                String desc = switch (cat) {
                    case FOOD -> foodDesc[(i + j) % foodDesc.length];
                    case TRANSPORT -> transportDesc[(i + j) % transportDesc.length];
                    case SHOPPING -> shoppingDesc[(i + j) % shoppingDesc.length];
                    case BILLS -> billsDesc[(i + j) % billsDesc.length];
                    case EDUCATION -> eduDesc[(i + j) % eduDesc.length];
                    case PERSONAL -> personalDesc[(i + j) % personalDesc.length];
                    case ENTERTAINMENT -> entDesc[(i + j) % entDesc.length];
                    default -> "General Expense";
                };
                long baseAmt = switch (cat) {
                    case BILLS -> 950L + ((i * 73L + j * 140L) % 2400L);
                    case SHOPPING -> 1150L + ((i * 97L + j * 180L) % 2600L);
                    case FOOD -> 340L + ((i * 53L + j * 115L) % 1450L);
                    case TRANSPORT -> 260L + ((i * 41L + j * 95L) % 1100L);
                    case EDUCATION -> 890L + ((i * 61L + j * 120L) % 1800L);
                    case ENTERTAINMENT -> 480L + ((i * 37L + j * 130L) % 1200L);
                    case PERSONAL -> 520L + ((i * 43L + j * 90L) % 1300L);
                    default -> 500L;
                };
                BigDecimal amt = BigDecimal.valueOf(baseAmt);
                // Keep 1 realistic FAILED attempt on every 5th user (does not alter balance)
                String status = (j == 9 && i % 5 == 4) ? "FAILED" : "SUCCESS";
                LocalDateTime ts = now.minusDays(expDays[j])
                        .withHour(9 + ((i + j) % 11))
                        .withMinute((i * 11 + j * 7) % 59);
                if (ts.isAfter(now)) {
                    ts = now.minusMinutes(15 + j);
                }

                txs.add(new PlannedTransaction(
                        DEMO_IDEMPOTENCY_PREFIX + uTag + "-exp" + (j + 1),
                        i, -1, TransactionType.EXPENSE, cat, amt, status, desc, ts));

                if ("SUCCESS".equals(status) && YearMonth.from(ts).toString().equals(currentPeriod)) {
                    currentMonthSpend.get(i).merge(cat, amt, BigDecimal::add);
                }
            }

            // 2 Withdrawals per member
            txs.add(new PlannedTransaction(
                    DEMO_IDEMPOTENCY_PREFIX + uTag + "-wd1",
                    i, -1, TransactionType.WITHDRAWAL, TransactionCategory.WITHDRAWAL,
                    BigDecimal.valueOf(1500 + (i % 5) * 500L), "SUCCESS",
                    "ATM Cash Withdrawal", now.minusDays(22).withHour(16).withMinute(40)));
            txs.add(new PlannedTransaction(
                    DEMO_IDEMPOTENCY_PREFIX + uTag + "-wd2",
                    i, -1, TransactionType.WITHDRAWAL, TransactionCategory.WITHDRAWAL,
                    BigDecimal.valueOf(2000 + (i % 4) * 500L), "SUCCESS",
                    "Bank Branch Withdrawal", now.minusDays(5).withHour(12).withMinute(5)));
        }

        // 2. Member-to-Member P2P Transfers (75 total: 5 spotlight + 70 ring/cross transfers)
        int transferSeq = 1;
        // 5 explicit prompt spotlight examples
        int[][] spotlightPairs = {
            {0, 2}, // Aarav -> Rahul ₹2,500
            {3, 5}, // Priya -> Sneha ₹1,200
            {6, 4}, // Karthik -> Arjun ₹3,000
            {7, 9}, // Divya -> Neha ₹750
            {8, 10} // Rohit -> Aditya ₹5,000
        };
        BigDecimal[] spotlightAmounts = {
            bd("2500"), bd("1200"), bd("3000"), bd("750"), bd("5000")
        };
        String[] spotlightNotes = {
            "Project equipment split",
            "Weekend dinner share",
            "Intercity travel & tickets",
            "Group gift contribution",
            "Shared apartment security split"
        };
        int[] spotlightDays = {1, 2, 4, 6, 8};

        for (int k = 0; k < spotlightPairs.length; k++) {
            txs.add(new PlannedTransaction(
                    String.format(Locale.ROOT, "%strf-%03d", DEMO_IDEMPOTENCY_PREFIX, transferSeq++),
                    spotlightPairs[k][0], spotlightPairs[k][1],
                    TransactionType.TRANSFER, TransactionCategory.TRANSFER,
                    spotlightAmounts[k], "SUCCESS", spotlightNotes[k],
                    now.minusDays(spotlightDays[k]).withHour(15).withMinute(10 + k)));
        }

        String[] peerNotes = {
            "Lunch split settlement", "Shared cab fare", "Team event pool",
            "Monthly WiFi split", "Birthday dinner share", "Freelance review fee",
            "Concert pass refund", "Gym buddy membership split"
        };
        // Ring & cross transfers so every member both sends and receives multiple times (3 waves of 25 -> 75, or 70 more = 75 total)
        for (int i = 0; i < 25; i++) {
            // Wave A
            int r1 = (i + 1) % 25;
            txs.add(new PlannedTransaction(
                    String.format(Locale.ROOT, "%strf-%03d", DEMO_IDEMPOTENCY_PREFIX, transferSeq++),
                    i, r1, TransactionType.TRANSFER, TransactionCategory.TRANSFER,
                    BigDecimal.valueOf(650 + (i * 125L) % 1850L), "SUCCESS",
                    peerNotes[i % peerNotes.length],
                    now.minusDays(36 - (i % 15)).withHour(13).withMinute(5)));

            // Wave B
            int r2 = (i + 4) % 25;
            txs.add(new PlannedTransaction(
                    String.format(Locale.ROOT, "%strf-%03d", DEMO_IDEMPOTENCY_PREFIX, transferSeq++),
                    i, r2, TransactionType.TRANSFER, TransactionCategory.TRANSFER,
                    BigDecimal.valueOf(850 + (i * 175L) % 2400L), "SUCCESS",
                    peerNotes[(i + 3) % peerNotes.length],
                    now.minusDays(18 - (i % 10)).withHour(17).withMinute(25)));

            // Wave C (skip last 5 so total transfers = 5 + 25 + 25 + 20 = 75 transfers cleanly!)
            if (i < 20) {
                int r3 = (i + 9) % 25;
                txs.add(new PlannedTransaction(
                        String.format(Locale.ROOT, "%strf-%03d", DEMO_IDEMPOTENCY_PREFIX, transferSeq++),
                        i, r3, TransactionType.TRANSFER, TransactionCategory.TRANSFER,
                        BigDecimal.valueOf(500 + (i * 150L) % 2100L), "SUCCESS",
                        peerNotes[(i + 5) % peerNotes.length],
                        now.minusDays(9 - (i % 7)).withHour(18).withMinute(40)));
            }
        }
        int totalTransfers = transferSeq - 1; // 75

        // Sort all transactions chronologically and verify running balance >= 0 for every member
        txs.sort(Comparator.comparing(PlannedTransaction::timestamp)
                .thenComparing(PlannedTransaction::idempotencyKey));

        BigDecimal[] running = new BigDecimal[25];
        Arrays.fill(running, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));

        for (PlannedTransaction tx : txs) {
            if (!"SUCCESS".equalsIgnoreCase(tx.status())) {
                continue;
            }
            if (tx.senderIndex() >= 0) {
                running[tx.senderIndex()] = running[tx.senderIndex()].subtract(tx.amount());
                if (running[tx.senderIndex()].compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalStateException("Planned balance became negative for member index "
                            + tx.senderIndex() + " at " + tx.idempotencyKey() + ": " + running[tx.senderIndex()]);
                }
            }
            if (tx.receiverIndex() >= 0) {
                running[tx.receiverIndex()] = running[tx.receiverIndex()].add(tx.amount());
            }
        }

        // Ensure all 25 final balances are strictly unique (if any collision occurs, differentiate opening deposit cleanly)
        Set<BigDecimal> seenBalances = new HashSet<>();
        for (int i = 0; i < 25; i++) {
            if (!seenBalances.add(running[i])) {
                BigDecimal bump = BigDecimal.valueOf(137L * (i + 1));
                for (int t = 0; t < txs.size(); t++) {
                    PlannedTransaction pt = txs.get(t);
                    if (pt.idempotencyKey().endsWith("-open") && pt.receiverIndex() == i) {
                        txs.set(t, new PlannedTransaction(
                                pt.idempotencyKey(), pt.senderIndex(), pt.receiverIndex(),
                                pt.type(), pt.expectedCategory(), pt.amount().add(bump),
                                pt.status(), pt.description(), pt.timestamp()));
                        running[i] = running[i].add(bump);
                        break;
                    }
                }
                seenBalances.add(running[i]);
            }
        }

        // 3. Budgets for current month (varied: below, close ~85-95%, and over >105%)
        List<PlannedBudget> budgets = new ArrayList<>();
        TransactionCategory[] budgetCats = {
            TransactionCategory.FOOD,
            TransactionCategory.SHOPPING,
            TransactionCategory.TRANSPORT,
            TransactionCategory.BILLS,
            TransactionCategory.ENTERTAINMENT
        };
        for (int i = 0; i < 25; i++) {
            for (int c = 0; c < budgetCats.length; c++) {
                TransactionCategory cat = budgetCats[c];
                BigDecimal spentThisMonth = currentMonthSpend.get(i).getOrDefault(cat, BigDecimal.ZERO);
                BigDecimal allocated;
                if (spentThisMonth.compareTo(BigDecimal.ZERO) > 0) {
                    int mode = (i + c) % 3;
                    if (mode == 0) {
                        // Over budget (spent is ~115% of allocated)
                        allocated = spentThisMonth.multiply(new BigDecimal("0.85")).setScale(0, RoundingMode.HALF_UP);
                    } else if (mode == 1) {
                        // Close to budget (~88% used)
                        allocated = spentThisMonth.multiply(new BigDecimal("1.14")).setScale(0, RoundingMode.HALF_UP);
                    } else {
                        // Comfortably below budget (~52% used)
                        allocated = spentThisMonth.multiply(new BigDecimal("1.95")).setScale(0, RoundingMode.HALF_UP);
                    }
                    allocated = allocated.max(bd("1000"));
                } else {
                    allocated = BigDecimal.valueOf(2500L + ((i + c) % 5) * 1000L);
                }
                budgets.add(new PlannedBudget(i, cat, allocated.setScale(2, RoundingMode.HALF_UP), currentPeriod));
            }
        }

        // 4. Spending Limits (Daily / Weekly / Monthly calibrated around actual activity)
        List<PlannedLimit> limits = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            limits.add(new PlannedLimit(i, SpendingLimitType.DAILY, BigDecimal.valueOf(2000L + (i % 4) * 500L).setScale(2, RoundingMode.HALF_UP)));
            limits.add(new PlannedLimit(i, SpendingLimitType.WEEKLY, BigDecimal.valueOf(6000L + (i % 5) * 1500L).setScale(2, RoundingMode.HALF_UP)));
            if (i % 2 == 0) {
                limits.add(new PlannedLimit(i, SpendingLimitType.MONTHLY, BigDecimal.valueOf(18000L + (i % 6) * 4000L).setScale(2, RoundingMode.HALF_UP)));
            }
        }

        // 5. Contacts (5 contacts per member among peers)
        List<int[]> contactPairs = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            for (int offset = 1; offset <= 5; offset++) {
                contactPairs.add(new int[]{i, (i + offset) % 25});
            }
        }

        // 6. Payment Requests (PENDING, PAID linked to real transfers, REJECTED, EXPIRED)
        List<PlannedPaymentRequest> paymentRequests = new ArrayList<>();
        paymentRequests.add(new PlannedPaymentRequest(2, 0, bd("2500"), "PAID", 7, DEMO_IDEMPOTENCY_PREFIX + "trf-001"));
        paymentRequests.add(new PlannedPaymentRequest(5, 3, bd("1200"), "PAID", 7, DEMO_IDEMPOTENCY_PREFIX + "trf-002"));
        paymentRequests.add(new PlannedPaymentRequest(4, 6, bd("3000"), "PAID", 7, DEMO_IDEMPOTENCY_PREFIX + "trf-003"));
        paymentRequests.add(new PlannedPaymentRequest(9, 7, bd("750"), "PAID", 7, DEMO_IDEMPOTENCY_PREFIX + "trf-004"));
        paymentRequests.add(new PlannedPaymentRequest(10, 8, bd("5000"), "PAID", 7, DEMO_IDEMPOTENCY_PREFIX + "trf-005"));

        // Active pending requests across members (including Aarav incoming & outgoing for live demo)
        paymentRequests.add(new PlannedPaymentRequest(1, 0, bd("650"), "PENDING", 6, null));
        paymentRequests.add(new PlannedPaymentRequest(0, 1, bd("900"), "PENDING", 6, null));
        for (int i = 2; i < 20; i++) {
            int payer = (i + 2) % 25;
            BigDecimal amt = BigDecimal.valueOf(450L + (i * 110L));
            String st = (i % 5 == 0) ? "REJECTED" : (i % 7 == 0) ? "EXPIRED" : "PENDING";
            int expDays = "EXPIRED".equals(st) ? -2 : 5;
            paymentRequests.add(new PlannedPaymentRequest(i, payer, amt.setScale(2, RoundingMode.HALF_UP), st, expDays, null));
        }

        // 7. Chat messages & in-chat payment requests
        List<PlannedChat> chats = new ArrayList<>();
        chats.add(new PlannedChat(0, 2, "Hey Rahul, sending over the project equipment split now. " + DEMO_CHAT_MARKER, false, null, null, null, 1));
        chats.add(new PlannedChat(2, 0, "Got it Aarav, thanks! Also can we split dinner from yesterday? " + DEMO_CHAT_MARKER, true, bd("420"), "PENDING", null, 0));
        chats.add(new PlannedChat(1, 0, "Aarav, sharing the cab fare request here. " + DEMO_CHAT_MARKER, true, bd("280"), "PENDING", null, 0));
        chats.add(new PlannedChat(3, 5, "Sent you ₹1,200 for our weekend dinner! " + DEMO_CHAT_MARKER, true, bd("1200"), "PAID", DEMO_IDEMPOTENCY_PREFIX + "trf-002", 2));
        chats.add(new PlannedChat(6, 4, "Arjun, transferred ₹3,000 for the concert & travel tickets. " + DEMO_CHAT_MARKER, true, bd("3000"), "PAID", DEMO_IDEMPOTENCY_PREFIX + "trf-003", 4));
        chats.add(new PlannedChat(7, 9, "Cancelled duplicate coffee split request. " + DEMO_CHAT_MARKER, true, bd("180"), "CANCELLED", null, 3));

        return new DemoDatasetPlan(members, txs, budgets, limits, contactPairs, paymentRequests, chats, running, totalTransfers);
    }

    // ------------------------------------------------------------------
    // MySQL Seed & Safe Reset Execution
    // ------------------------------------------------------------------

    public static SeedSummary seedAll() throws SQLException {
        SchemaEnsurer.ensureSchema();
        DemoDatasetPlan plan = buildDatasetPlan(LocalDateTime.now());
        SeedSummary summary = new SeedSummary();

        // 1. Ensure all 25 users + accounts exist via real RegistrationService
        List<AccountBinding> bindings = ensureDemoMembers(plan.members, summary);
        Map<Integer, AccountBinding> byIdx = new HashMap<>();
        for (AccountBinding b : bindings) {
            byIdx.put(b.index(), b);
        }

        // 2. Apply planned transactions & transfers idempotently in chronological order
        for (PlannedTransaction tx : plan.transactions) {
            boolean inserted = tx.isTransfer()
                    ? applyPlannedTransfer(tx, byIdx.get(tx.senderIndex()), byIdx.get(tx.receiverIndex()))
                    : applyPlannedSingleSideTransaction(tx,
                            tx.senderIndex() >= 0 ? byIdx.get(tx.senderIndex()) : null,
                            tx.receiverIndex() >= 0 ? byIdx.get(tx.receiverIndex()) : null);
            if (inserted) {
                summary.transactionsInserted++;
                if (tx.isTransfer()) {
                    summary.transfersInserted++;
                }
            } else {
                summary.transactionsSkipped++;
            }
        }

        // 3. Budgets
        JdbcBudgetDao budgetDao = new JdbcBudgetDao();
        for (PlannedBudget pb : plan.budgets) {
            AccountBinding b = byIdx.get(pb.memberIndex());
            Optional<Budget> existing = budgetDao.findByUserIdCategoryAndPeriod(
                    String.valueOf(b.userId()), pb.category(), pb.period());
            if (existing.isEmpty()) {
                budgetDao.save(new Budget(null, String.valueOf(b.userId()), pb.category(), pb.allocatedAmount(), pb.period()));
                summary.budgetsUpserted++;
            }
        }

        // 4. Spending limits & alerts
        JdbcSpendingLimitDao limitDao = new JdbcSpendingLimitDao();
        for (PlannedLimit pl : plan.limits) {
            AccountBinding b = byIdx.get(pl.memberIndex());
            Optional<SpendingLimit> existing = limitDao.findByAccountIdAndType(String.valueOf(b.accountId()), pl.type());
            if (existing.isEmpty()) {
                limitDao.save(new SpendingLimit(String.valueOf(b.userId()), String.valueOf(b.accountId()),
                        pl.type(), pl.limitAmount()));
                summary.limitsUpserted++;
            }
        }
        for (AccountBinding b : bindings) {
            summary.alertsCreated += evaluateAndPersistAlertsForAccount(limitDao, b);
        }

        // 5. Contacts
        for (int[] pair : plan.contactPairs) {
            AccountBinding owner = byIdx.get(pair[0]);
            AccountBinding target = byIdx.get(pair[1]);
            if (insertContactIfMissing(owner, target, AVATAR_COLORS[(pair[0] + pair[1]) % AVATAR_COLORS.length])) {
                summary.contactsInserted++;
            }
        }

        // 6. Payment Requests
        for (PlannedPaymentRequest pr : plan.paymentRequests) {
            AccountBinding requester = byIdx.get(pr.requesterIndex());
            AccountBinding payer = byIdx.get(pr.payerIndex());
            if (insertPaymentRequestIfMissing(requester, payer, pr)) {
                summary.paymentRequestsInserted++;
            }
        }

        // 7. Chat Messages
        for (PlannedChat pc : plan.chats) {
            AccountBinding sender = byIdx.get(pc.senderIndex());
            AccountBinding receiver = byIdx.get(pc.receiverIndex());
            if (insertChatMessageIfMissing(sender, receiver, pc)) {
                summary.chatMessagesInserted++;
            }
        }

        // 8. Seed initial security_state rows cleanly if missing
        JdbcSecurityStateDao secStateDao = new JdbcSecurityStateDao();
        for (AccountBinding b : bindings) {
            if (secStateDao.findByUserId(String.valueOf(b.userId())).isEmpty()) {
                secStateDao.resetFailedAttempts(String.valueOf(b.userId()));
            }
        }

        return summary;
    }

    private static List<AccountBinding> ensureDemoMembers(List<DemoMemberSpec> specs, SeedSummary summary) throws SQLException {
        RegistrationService regService = new RegistrationService();
        List<AccountBinding> bindings = new ArrayList<>(specs.size());
        for (DemoMemberSpec spec : specs) {
            AccountBinding existing = findBindingByEmail(spec.email());
            if (existing != null) {
                summary.membersExisting++;
                bindings.add(new AccountBinding(spec.index(), existing.userId(), existing.accountId(),
                        existing.accountNumber(), existing.fullName(), existing.email()));
                continue;
            }
            RegistrationService.Result res = regService.register(spec.fullName(), spec.email(), spec.phone(), DEMO_PASSWORD);
            if (!res.success) {
                throw new IllegalStateException("Failed registering demo member " + spec.email() + ": " + res.message);
            }
            summary.membersCreated++;
            AccountBinding created = findBindingByEmail(spec.email());
            if (created == null) {
                throw new IllegalStateException("Registered demo member not found afterwards: " + spec.email());
            }
            bindings.add(new AccountBinding(spec.index(), created.userId(), created.accountId(),
                    created.accountNumber(), created.fullName(), created.email()));
        }
        return bindings;
    }

    private static AccountBinding findBindingByEmail(String email) throws SQLException {
        String sql = "SELECT u.user_id, u.full_name, u.email, a.account_id, a.account_number " +
                     "FROM users u JOIN accounts a ON a.user_id = u.user_id WHERE u.email = ? LIMIT 1";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new AccountBinding(-1, rs.getLong("user_id"), rs.getLong("account_id"),
                            rs.getString("account_number"), rs.getString("full_name"), rs.getString("email"));
                }
            }
        }
        return null;
    }

    private static boolean applyPlannedSingleSideTransaction(PlannedTransaction tx,
                                                             AccountBinding sender,
                                                             AccountBinding receiver) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (idempotencyExists(conn, tx.idempotencyKey())) {
                    conn.commit();
                    return false;
                }
                Long senderAcctId = sender == null ? null : sender.accountId();
                Long receiverAcctId = receiver == null ? null : receiver.accountId();
                AccountBinding target = sender != null ? sender : receiver;
                BigDecimal currentBalance = lockBalanceForUpdate(conn, target.accountId());

                if ("SUCCESS".equalsIgnoreCase(tx.status())) {
                    BigDecimal newBalance;
                    if (tx.type() == TransactionType.DEPOSIT) {
                        newBalance = currentBalance.add(tx.amount());
                    } else {
                        if (currentBalance.compareTo(tx.amount()) < 0) {
                            throw new IllegalStateException("Insufficient balance during seed for "
                                    + target.email() + " on " + tx.idempotencyKey());
                        }
                        newBalance = currentBalance.subtract(tx.amount());
                    }
                    updateAccountBalance(conn, target.accountId(), newBalance);
                }

                insertTransactionRow(conn, senderAcctId, receiverAcctId, tx.type().name(),
                        tx.amount(), tx.status(), tx.idempotencyKey(), tx.description(), tx.timestamp());
                conn.commit();
                return true;
            } catch (Exception e) {
                conn.rollback();
                if (e instanceof SQLException sqle) {
                    throw sqle;
                }
                throw new RuntimeException(e.getMessage(), e);
            }
        }
    }

    private static boolean applyPlannedTransfer(PlannedTransaction tx,
                                                AccountBinding sender,
                                                AccountBinding receiver) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (idempotencyExists(conn, tx.idempotencyKey())) {
                    conn.commit();
                    return false;
                }
                // Lock in deterministic account_id order to eliminate deadlock risk
                long first = Math.min(sender.accountId(), receiver.accountId());
                long second = Math.max(sender.accountId(), receiver.accountId());
                Map<Long, BigDecimal> balances = new HashMap<>(2);
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT account_id, balance FROM accounts WHERE account_id IN (?, ?) ORDER BY account_id FOR UPDATE")) {
                    ps.setLong(1, first);
                    ps.setLong(2, second);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            balances.put(rs.getLong("account_id"), rs.getBigDecimal("balance"));
                        }
                    }
                }
                BigDecimal senderBefore = balances.get(sender.accountId());
                BigDecimal receiverBefore = balances.get(receiver.accountId());
                if (senderBefore == null || receiverBefore == null) {
                    throw new IllegalStateException("Missing account lock for transfer " + tx.idempotencyKey());
                }
                if (senderBefore.compareTo(tx.amount()) < 0) {
                    throw new IllegalStateException("Insufficient balance for transfer " + tx.idempotencyKey()
                            + " from " + sender.email() + ": " + senderBefore + " < " + tx.amount());
                }

                BigDecimal senderAfter = senderBefore.subtract(tx.amount());
                BigDecimal receiverAfter = receiverBefore.add(tx.amount());
                updateAccountBalance(conn, sender.accountId(), senderAfter);
                updateAccountBalance(conn, receiver.accountId(), receiverAfter);

                long txId = insertTransactionRow(conn, sender.accountId(), receiver.accountId(),
                        "TRANSFER", tx.amount(), tx.status(), tx.idempotencyKey(), tx.description(), tx.timestamp());

                // Verify balances moved strictly atomically
                if (senderBefore.subtract(senderAfter).compareTo(tx.amount()) != 0
                        || receiverAfter.subtract(receiverBefore).compareTo(tx.amount()) != 0) {
                    throw new IllegalStateException("Post-transfer balance reconciliation mismatch for " + tx.idempotencyKey());
                }

                // Audit event
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO security_events (user_id, session_id, transaction_id, action_type, verification_status, reason_code, event_details, event_time) " +
                        "VALUES (?, NULL, ?, 'TRANSFER_AUTHORIZATION', 'SUCCESS', 'DEMO_SEED_TRANSFER', NULL, ?)")) {
                    ps.setLong(1, sender.userId());
                    ps.setLong(2, txId);
                    ps.setTimestamp(3, Timestamp.valueOf(tx.timestamp()));
                    ps.executeUpdate();
                }

                conn.commit();
                return true;
            } catch (Exception e) {
                conn.rollback();
                if (e instanceof SQLException sqle) {
                    throw sqle;
                }
                throw new RuntimeException(e.getMessage(), e);
            }
        }
    }

    private static boolean idempotencyExists(Connection conn, String key) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM transactions WHERE idempotency_key = ? LIMIT 1")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static BigDecimal lockBalanceForUpdate(Connection conn, long accountId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT balance FROM accounts WHERE account_id = ? FOR UPDATE")) {
            ps.setLong(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Account not found: " + accountId);
                }
                return rs.getBigDecimal("balance");
            }
        }
    }

    private static void updateAccountBalance(Connection conn, long accountId, BigDecimal balance) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE accounts SET balance = ? WHERE account_id = ?")) {
            ps.setBigDecimal(1, balance);
            ps.setLong(2, accountId);
            if (ps.executeUpdate() != 1) {
                throw new SQLException("Account balance update affected unexpected row count for " + accountId);
            }
        }
    }

    private static long insertTransactionRow(Connection conn, Long senderAccountId, Long receiverAccountId,
                                             String dbType, BigDecimal amount, String status,
                                             String idempotencyKey, String description,
                                             LocalDateTime timestamp) throws SQLException {
        String sql = "INSERT INTO transactions (sender_account_id, receiver_account_id, transaction_type, " +
                     "amount, status, idempotency_key, description, created_at, completed_at) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            JdbcUtils.setNullableLong(ps, 1, senderAccountId);
            JdbcUtils.setNullableLong(ps, 2, receiverAccountId);
            ps.setString(3, dbType);
            ps.setBigDecimal(4, amount);
            ps.setString(5, status);
            ps.setString(6, idempotencyKey);
            ps.setString(7, description);
            Timestamp ts = Timestamp.valueOf(timestamp);
            ps.setTimestamp(8, ts);
            if ("SUCCESS".equalsIgnoreCase(status)) {
                ps.setTimestamp(9, ts);
            } else {
                ps.setNull(9, java.sql.Types.TIMESTAMP);
            }
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        }
        throw new SQLException("Transaction insert failed to generate ID for " + idempotencyKey);
    }

    private static int evaluateAndPersistAlertsForAccount(JdbcSpendingLimitDao dao, AccountBinding b) throws SQLException {
        int created = 0;
        String uid = String.valueOf(b.userId());
        List<SpendingLimit> limits = dao.findByAccountId(String.valueOf(b.accountId()));
        LocalDateTime now = LocalDateTime.now();
        for (SpendingLimit limit : limits) {
            if (limit.getLimitAmount() == null || limit.getLimitAmount().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            SpendingLimitType type = limit.getLimitType();
            LocalDateTime from = switch (type) {
                case DAILY -> LocalDate.now().atStartOfDay();
                case WEEKLY -> LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay();
                case MONTHLY -> LocalDate.now().withDayOfMonth(1).atStartOfDay();
            };
            String periodKey = switch (type) {
                case DAILY -> now.format(DateTimeFormatter.ISO_LOCAL_DATE);
                case WEEKLY -> {
                    int week = now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
                    yield now.getYear() + "-W" + (week < 10 ? "0" + week : week);
                }
                case MONTHLY -> now.format(DateTimeFormatter.ofPattern("yyyy-MM"));
            };
            BigDecimal spent = sumAccountSpentSince(b.accountId(), from);
            BigDecimal lim = limit.getLimitAmount();
            int pct = spent.multiply(BigDecimal.valueOf(100)).divide(lim, 0, RoundingMode.HALF_UP).intValue();
            int threshold = 0;
            String msg = null;
            if (pct > 100) {
                threshold = 101;
                msg = type.getDisplayName() + " exceeded by ₹" + spent.subtract(lim).setScale(2, RoundingMode.HALF_UP);
            } else if (pct == 100) {
                threshold = 100;
                msg = "Reached 100% of " + type.getDisplayName().toLowerCase(Locale.ROOT);
            } else if (pct >= 80) {
                threshold = 80;
                msg = "Used " + pct + "% of " + type.getDisplayName().toLowerCase(Locale.ROOT);
            } else if (pct >= 50) {
                threshold = 50;
                msg = "Reached 50% of " + type.getDisplayName().toLowerCase(Locale.ROOT);
            }
            if (threshold > 0 && !dao.hasAlertBeenIssued(uid, type, threshold, periodKey)) {
                dao.saveAlert(new SpendingAlert(null, uid, type, threshold, spent, lim, msg, now, periodKey));
                created++;
            }
        }
        return created;
    }

    private static BigDecimal sumAccountSpentSince(long accountId, LocalDateTime from) throws SQLException {
        String sql = "SELECT COALESCE(SUM(amount), 0) AS spent FROM transactions " +
                     "WHERE sender_account_id = ? AND status = 'SUCCESS' " +
                     "AND transaction_type IN ('TRANSFER','WITHDRAWAL','EXPENSE','PAYMENT_REQUEST') " +
                     "AND created_at >= ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, accountId);
            ps.setTimestamp(2, Timestamp.valueOf(from));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BigDecimal v = rs.getBigDecimal("spent");
                    return v == null ? BigDecimal.ZERO : v;
                }
            }
        }
        return BigDecimal.ZERO;
    }

    private static boolean insertContactIfMissing(AccountBinding owner, AccountBinding target, String color) throws SQLException {
        String sql = "INSERT IGNORE INTO contacts (owner_user_id, contact_user_id, name, mobile_number, payment_id, avatar_color) " +
                     "SELECT ?, ?, ?, COALESCE(phone, ?), ?, ? FROM users WHERE user_id = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, owner.userId());
            ps.setLong(2, target.userId());
            ps.setString(3, target.fullName());
            ps.setString(4, target.accountNumber());
            ps.setString(5, target.email());
            ps.setString(6, color);
            ps.setLong(7, target.userId());
            return ps.executeUpdate() > 0;
        }
    }

    private static boolean insertPaymentRequestIfMissing(AccountBinding requester, AccountBinding payer,
                                                         PlannedPaymentRequest pr) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Long settledTxId = null;
            if (pr.settledTransferKey() != null) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT transaction_id FROM transactions WHERE idempotency_key = ? LIMIT 1")) {
                    ps.setString(1, pr.settledTransferKey());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            settledTxId = rs.getLong(1);
                        }
                    }
                }
            }

            try (PreparedStatement check = conn.prepareStatement(
                    "SELECT 1 FROM payment_requests WHERE requester_account_id = ? AND payer_account_id = ? AND amount = ? AND status = ? LIMIT 1")) {
                check.setLong(1, requester.accountId());
                check.setLong(2, payer.accountId());
                check.setBigDecimal(3, pr.amount());
                check.setString(4, pr.status());
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) {
                        return false;
                    }
                }
            }

            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO payment_requests (requester_account_id, payer_account_id, amount, status, expires_at, settled_transaction_id, created_at) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                LocalDateTime createdAt = LocalDateTime.now().minusDays(Math.max(0, 3 - Math.abs(pr.expiresOffsetDays())));
                LocalDateTime expiresAt = LocalDateTime.now().plusDays(pr.expiresOffsetDays());
                ins.setLong(1, requester.accountId());
                ins.setLong(2, payer.accountId());
                ins.setBigDecimal(3, pr.amount());
                ins.setString(4, pr.status());
                ins.setTimestamp(5, Timestamp.valueOf(expiresAt));
                JdbcUtils.setNullableLong(ins, 6, settledTxId);
                ins.setTimestamp(7, Timestamp.valueOf(createdAt));
                return ins.executeUpdate() > 0;
            }
        }
    }

    private static boolean insertChatMessageIfMissing(AccountBinding sender, AccountBinding receiver, PlannedChat pc) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            String ref = null;
            if (pc.settledTransferKey() != null) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT transaction_id FROM transactions WHERE idempotency_key = ? LIMIT 1")) {
                    ps.setString(1, pc.settledTransferKey());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            ref = String.format("FTX-%08d", rs.getLong(1));
                        }
                    }
                }
            }
            try (PreparedStatement check = conn.prepareStatement(
                    "SELECT 1 FROM chat_messages WHERE sender_user_id = ? AND receiver_user_id = ? AND message_text = ? LIMIT 1")) {
                check.setLong(1, sender.userId());
                check.setLong(2, receiver.userId());
                check.setString(3, pc.messageText());
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) {
                        return false;
                    }
                }
            }
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO chat_messages (sender_user_id, receiver_user_id, message_text, is_payment_request, request_amount, request_status, reference_number, created_at) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                ins.setLong(1, sender.userId());
                ins.setLong(2, receiver.userId());
                ins.setString(3, pc.messageText());
                ins.setBoolean(4, pc.isPaymentRequest());
                if (pc.requestAmount() == null) {
                    ins.setNull(5, java.sql.Types.DECIMAL);
                } else {
                    ins.setBigDecimal(5, pc.requestAmount());
                }
                JdbcUtils.setNullableString(ins, 6, pc.requestStatus());
                JdbcUtils.setNullableString(ins, 7, ref);
                ins.setTimestamp(8, Timestamp.valueOf(LocalDateTime.now().minusDays(pc.daysAgo())));
                return ins.executeUpdate() > 0;
            }
        }
    }

    /**
     * Deletes ONLY users matching {@code %@demo.fintrack.in} and their dependent rows,
     * preserving all non-demo personal/real user records.
     */
    public static int resetDemoDataOnly(boolean explicitConfirm) throws SQLException {
        if (!explicitConfirm) {
            throw new IllegalStateException("Refusing demo reset without explicit confirmation.");
        }
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                List<Long> demoUserIds = new ArrayList<>();
                List<Long> demoAccountIds = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT u.user_id, a.account_id FROM users u LEFT JOIN accounts a ON a.user_id = u.user_id " +
                        "WHERE u.email LIKE ?")) {
                    ps.setString(1, "%" + DEMO_EMAIL_DOMAIN);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            demoUserIds.add(rs.getLong("user_id"));
                            long aid = rs.getLong("account_id");
                            if (!rs.wasNull() && aid > 0) {
                                demoAccountIds.add(aid);
                            }
                        }
                    }
                }
                if (demoUserIds.isEmpty()) {
                    conn.commit();
                    return 0;
                }

                String userIn = inClause(demoUserIds);
                String acctIn = inClause(demoAccountIds);

                execDelete(conn, "DELETE FROM security_events WHERE user_id IN " + userIn);
                execDelete(conn, "DELETE FROM verification_grants WHERE user_id IN " + userIn);
                execDelete(conn, "DELETE FROM auth_sessions WHERE user_id IN " + userIn);
                execDelete(conn, "DELETE FROM security_state WHERE user_id IN " + userIn);
                execDelete(conn, "DELETE FROM spending_alerts WHERE user_id IN " + userIn);
                execDelete(conn, "DELETE FROM budgets WHERE user_id IN " + userIn);
                execDelete(conn, "DELETE FROM contacts WHERE owner_user_id IN " + userIn + " OR contact_user_id IN " + userIn);
                execDelete(conn, "DELETE FROM chat_messages WHERE sender_user_id IN " + userIn + " OR receiver_user_id IN " + userIn);

                if (!demoAccountIds.isEmpty()) {
                    execDelete(conn, "DELETE FROM payment_requests WHERE requester_account_id IN " + acctIn + " OR payer_account_id IN " + acctIn);
                    execDelete(conn, "DELETE FROM spending_limits WHERE account_id IN " + acctIn);
                    execDelete(conn, "DELETE FROM transactions WHERE sender_account_id IN " + acctIn + " OR receiver_account_id IN " + acctIn);
                    execDelete(conn, "DELETE FROM accounts WHERE account_id IN " + acctIn);
                }
                int deletedUsers = execDelete(conn, "DELETE FROM users WHERE user_id IN " + userIn);
                conn.commit();
                return deletedUsers;
            } catch (Exception e) {
                conn.rollback();
                if (e instanceof SQLException sqle) {
                    throw sqle;
                }
                throw new RuntimeException(e.getMessage(), e);
            }
        }
    }

    private static String inClause(List<Long> ids) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(ids.get(i));
        }
        return sb.append(')').toString();
    }

    private static int execDelete(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement()) {
            return st.executeUpdate(sql);
        }
    }

    // ------------------------------------------------------------------
    // Post-Seed Verification
    // ------------------------------------------------------------------

    public static VerificationReport verifySeededData() throws SQLException {
        VerificationReport report = new VerificationReport();
        try (Connection conn = DatabaseConnection.getConnection()) {
            List<AccountBinding> bindings = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT u.user_id, u.full_name, u.email, a.account_id, a.account_number, a.balance " +
                    "FROM users u LEFT JOIN accounts a ON a.user_id = u.user_id WHERE u.email LIKE ? ORDER BY u.user_id")) {
                ps.setString(1, "%" + DEMO_EMAIL_DOMAIN);
                Set<BigDecimal> uniqueBalances = new HashSet<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        report.demoUsersFound++;
                        long aid = rs.getLong("account_id");
                        if (!rs.wasNull() && aid > 0) {
                            report.demoAccountsFound++;
                            uniqueBalances.add(rs.getBigDecimal("balance").setScale(2, RoundingMode.HALF_UP));
                            bindings.add(new AccountBinding(bindings.size(), rs.getLong("user_id"), aid,
                                    rs.getString("account_number"), rs.getString("full_name"), rs.getString("email")));
                        }
                    }
                }
                report.distinctBalances = uniqueBalances.size();
            }

            if (report.demoUsersFound != 25) {
                report.errors.add("Expected 25 demo users, found " + report.demoUsersFound);
            }
            if (report.demoAccountsFound != 25) {
                report.errors.add("Expected 25 demo accounts, found " + report.demoAccountsFound);
            }

            boolean reconciled = true;
            for (AccountBinding b : bindings) {
                BigDecimal storedBalance;
                try (PreparedStatement ps = conn.prepareStatement("SELECT balance FROM accounts WHERE account_id = ?")) {
                    ps.setLong(1, b.accountId());
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        storedBalance = rs.getBigDecimal(1);
                    }
                }
                BigDecimal credits = querySum(conn,
                        "SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE receiver_account_id = ? AND status = 'SUCCESS'", b.accountId());
                BigDecimal debits = querySum(conn,
                        "SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE sender_account_id = ? AND status = 'SUCCESS'", b.accountId());
                BigDecimal netLedger = credits.subtract(debits);
                if (storedBalance.compareTo(netLedger) != 0) {
                    reconciled = false;
                    report.errors.add("Balance mismatch for " + b.email() + ": stored=" + storedBalance + ", ledgerNet=" + netLedger);
                }
            }
            report.allBalancesReconciled = reconciled;

            report.totalDemoTransactions = queryCount(conn,
                    "SELECT COUNT(*) FROM transactions WHERE idempotency_key LIKE '" + DEMO_IDEMPOTENCY_PREFIX + "%'");
            report.totalDemoTransfers = queryCount(conn,
                    "SELECT COUNT(*) FROM transactions WHERE idempotency_key LIKE '" + DEMO_IDEMPOTENCY_PREFIX + "trf-%'");
            report.totalDemoBudgets = queryCount(conn,
                    "SELECT COUNT(*) FROM budgets b JOIN users u ON b.user_id = u.user_id WHERE u.email LIKE '%" + DEMO_EMAIL_DOMAIN + "'");
            report.totalDemoLimits = queryCount(conn,
                    "SELECT COUNT(*) FROM spending_limits l JOIN accounts a ON l.account_id = a.account_id JOIN users u ON a.user_id = u.user_id WHERE u.email LIKE '%" + DEMO_EMAIL_DOMAIN + "'");
            report.totalDemoAlerts = queryCount(conn,
                    "SELECT COUNT(*) FROM spending_alerts s JOIN users u ON s.user_id = u.user_id WHERE u.email LIKE '%" + DEMO_EMAIL_DOMAIN + "'");
            report.totalDemoContacts = queryCount(conn,
                    "SELECT COUNT(*) FROM contacts c JOIN users u ON c.owner_user_id = u.user_id WHERE u.email LIKE '%" + DEMO_EMAIL_DOMAIN + "'");
            report.totalDemoChats = queryCount(conn,
                    "SELECT COUNT(*) FROM chat_messages c JOIN users u ON c.sender_user_id = u.user_id WHERE u.email LIKE '%" + DEMO_EMAIL_DOMAIN + "'");
            report.totalDemoRequests = queryCount(conn,
                    "SELECT COUNT(*) FROM payment_requests pr JOIN accounts a ON pr.requester_account_id = a.account_id JOIN users u ON a.user_id = u.user_id WHERE u.email LIKE '%" + DEMO_EMAIL_DOMAIN + "'");
            report.nonDemoUsersCount = queryCount(conn,
                    "SELECT COUNT(*) FROM users WHERE email NOT LIKE '%" + DEMO_EMAIL_DOMAIN + "'");

            // Verify ALL 25 demo logins through AuthService (real PBKDF2-HMAC-SHA256 verification)
            AuthService auth = new AuthService(new JdbcUserDao(), new JdbcAccountDao(), new JdbcSecurityStateDao());
            boolean loginsOk = bindings.size() == 25;
            for (AccountBinding b : bindings) {
                AuthService.LoginResult res = auth.authenticate(b.email(), DEMO_PASSWORD);
                if (!res.isSuccess()) {
                    loginsOk = false;
                    report.errors.add("AuthService failed login check for " + b.email() + ": " + res.getMessage());
                }
            }
            report.sampleLoginsVerified = loginsOk;
            if (bindings.size() == 25 && loginsOk) {
                writeVerifiedCredentialsDoc(conn, bindings);
            }
        }
        return report;
    }

    private static void writeVerifiedCredentialsDoc(Connection conn, List<AccountBinding> bindings) {
        StringBuilder md = new StringBuilder();
        md.append("# FinTrack — Verified 25 Demo Login Credentials\n\n");
        md.append("Generated directly from live MySQL `fintrack_new` after verifying PBKDF2-HMAC-SHA256 authentication via `AuthService` for all 25 accounts.\n\n");
        md.append("- **Shared Demo Password (all 25 accounts):** `").append(DEMO_PASSWORD).append("`\n");
        md.append("- **Application URL:** `http://127.0.0.1:8080/login`\n\n");
        md.append("| # | Full Name | Verified Login Email | Verified Account Number | Phone | Current Balance (₹) |\n");
        md.append("| :---: | :--- | :--- | :--- | :--- | ---: |\n");
        String sql = "SELECT u.phone, a.balance FROM users u JOIN accounts a ON a.user_id = u.user_id WHERE u.user_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int idx = 1;
            for (AccountBinding b : bindings) {
                ps.setLong(1, b.userId());
                String phone = "";
                BigDecimal bal = BigDecimal.ZERO;
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        phone = rs.getString("phone");
                        bal = rs.getBigDecimal("balance");
                    }
                }
                md.append("| ").append(idx++).append(" | ").append(b.fullName())
                  .append(" | `").append(b.email()).append("` | `").append(b.accountNumber())
                  .append("` | `").append(phone == null ? "" : phone).append("` | ₹")
                  .append(bal.setScale(2, RoundingMode.HALF_UP)).append(" |\n");
            }
            Path out = Paths.get("DEMO_LOGIN_CREDENTIALS.md");
            Files.writeString(out, md.toString(), StandardCharsets.UTF_8);
            System.out.println("Generated " + out.toAbsolutePath());
        } catch (SQLException | IOException e) {
            System.err.println("Warning: could not write DEMO_LOGIN_CREDENTIALS.md: " + e.getMessage());
        }
    }

    private static BigDecimal querySum(Connection conn, String sql, long accountId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                BigDecimal v = rs.getBigDecimal(1);
                return v == null ? BigDecimal.ZERO : v;
            }
        }
    }

    private static int queryCount(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static void printSeedSummary(SeedSummary s) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK 25-MEMBER DEMO DATA SEED SUMMARY");
        System.out.println("==================================================");
        System.out.println("Members created       : " + s.membersCreated);
        System.out.println("Members existing      : " + s.membersExisting);
        System.out.println("Transactions inserted : " + s.transactionsInserted + " (skipped existing: " + s.transactionsSkipped + ")");
        System.out.println("Transfers inserted    : " + s.transfersInserted);
        System.out.println("Budgets created       : " + s.budgetsUpserted);
        System.out.println("Spending limits added : " + s.limitsUpserted);
        System.out.println("Spending alerts saved : " + s.alertsCreated);
        System.out.println("Contacts linked       : " + s.contactsInserted);
        System.out.println("Payment requests added: " + s.paymentRequestsInserted);
        System.out.println("Chat messages added   : " + s.chatMessagesInserted);
    }

    private static void printVerificationReport(VerificationReport r) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK DEMO DATA INTEGRITY REPORT");
        System.out.println("==================================================");
        System.out.println("Demo users found      : " + r.demoUsersFound + " / 25");
        System.out.println("Demo accounts found   : " + r.demoAccountsFound + " / 25");
        System.out.println("Distinct balances     : " + r.distinctBalances + " / 25");
        System.out.println("Demo transactions     : " + r.totalDemoTransactions);
        System.out.println("Demo P2P transfers    : " + r.totalDemoTransfers);
        System.out.println("Demo budgets          : " + r.totalDemoBudgets);
        System.out.println("Demo spending limits  : " + r.totalDemoLimits);
        System.out.println("Demo spending alerts  : " + r.totalDemoAlerts);
        System.out.println("Demo contacts         : " + r.totalDemoContacts);
        System.out.println("Demo requests         : " + r.totalDemoRequests);
        System.out.println("Demo chat messages    : " + r.totalDemoChats);
        System.out.println("Non-demo users intact : " + r.nonDemoUsersCount);
        System.out.println("Balances reconciled   : " + r.allBalancesReconciled);
        System.out.println("AuthService logins OK : " + r.sampleLoginsVerified);
        if (!r.errors.isEmpty()) {
            System.err.println("Verification errors:");
            for (String err : r.errors) {
                System.err.println("  - " + err);
            }
        } else {
            System.out.println("STATUS: ALL INTEGRITY CHECKS PASSED");
        }
        System.out.println("==================================================");
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value).setScale(2, RoundingMode.HALF_UP);
    }
}
