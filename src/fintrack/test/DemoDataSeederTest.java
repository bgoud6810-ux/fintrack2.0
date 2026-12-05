package fintrack.test;

import fintrack.dao.InMemoryDataStore;
import fintrack.model.TransactionCategory;
import fintrack.model.TransactionType;
import fintrack.service.RegistrationService;
import fintrack.util.DemoDataSeeder;
import fintrack.util.DemoDataSeeder.DemoDatasetPlan;
import fintrack.util.DemoDataSeeder.DemoMemberSpec;
import fintrack.util.DemoDataSeeder.PlannedBudget;
import fintrack.util.DemoDataSeeder.PlannedChat;
import fintrack.util.DemoDataSeeder.PlannedPaymentRequest;
import fintrack.util.DemoDataSeeder.PlannedTransaction;
import fintrack.util.TransactionCategoryClassifier;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Offline unit & structural verification for {@link DemoDataSeeder} and
 * {@link TransactionCategoryClassifier}.
 */
public final class DemoDataSeederTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK 25-MEMBER DEMO SEEDER VERIFICATION    ");
        System.out.println("==================================================");

        run("Test 01: Exactly 25 distinct fictional members & Strong password policy", DemoDataSeederTest::test25Members);
        run("Test 02: 500-750 transactions with 30-60 day spread & unique idempotency keys", DemoDataSeederTest::testTransactionVolumeAndSpread);
        run("Test 03: Chronological ledger reconciliation & 25 distinct final balances", DemoDataSeederTest::testBalanceReconciliation);
        run("Test 04: Member-to-member transfers cover all 25 members & 5 spotlight pairs", DemoDataSeederTest::testPeerTransfers);
        run("Test 05: TransactionCategoryClassifier maps every expense category accurately", DemoDataSeederTest::testCategoryClassifier);
        run("Test 06: Budgets include below, close, and over-budget thresholds", DemoDataSeederTest::testBudgetVariety);
        run("Test 07: Contacts, payment request statuses & chat requests valid", DemoDataSeederTest::testContactsRequestsAndChat);
        run("Test 08: Safe reset refuses unconfirmed execution", DemoDataSeederTest::testSafeResetGuard);
        run("Test 09: RegistrationService generates unique collision-free account numbers", DemoDataSeederTest::testUniqueAccountNumbers);

        System.out.println("==================================================");
        System.out.println("DEMO SEEDER TEST SUMMARY: " + passed + " Passed, " + failed + " Failed.");
        System.out.println("==================================================");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void run(String name, Runnable r) {
        try {
            r.run();
            System.out.println("[PASS] " + name);
            passed++;
        } catch (Throwable t) {
            System.err.println("[FAIL] " + name + ": " + t.getMessage());
            t.printStackTrace();
            failed++;
        }
    }

    private static void test25Members() {
        List<DemoMemberSpec> members = DemoDataSeeder.memberSpecs();
        check(members.size() == 25, "Expected 25 members, got " + members.size());
        check("Strong".equals(RegistrationService.assessPasswordStrength(DemoDataSeeder.DEMO_PASSWORD)),
                "Demo password must satisfy Strong password strength");

        Set<String> names = new HashSet<>();
        Set<String> emails = new HashSet<>();
        Set<String> phones = new HashSet<>();
        Set<BigDecimal> openings = new HashSet<>();
        for (DemoMemberSpec m : members) {
            check(names.add(m.fullName()), "Duplicate name: " + m.fullName());
            check(emails.add(m.email()) && m.email().endsWith(DemoDataSeeder.DEMO_EMAIL_DOMAIN),
                    "Invalid/duplicate demo email: " + m.email());
            check(phones.add(m.phone()) && m.phone().matches("\\d{10}"),
                    "Invalid/duplicate demo phone: " + m.phone());
            check(openings.add(m.openingAmount()) && m.openingAmount().compareTo(BigDecimal.ZERO) > 0,
                    "Duplicate or non-positive opening amount");
        }
    }

    private static void testTransactionVolumeAndSpread() {
        LocalDateTime now = LocalDateTime.now();
        DemoDatasetPlan plan = DemoDataSeeder.buildDatasetPlan(now);
        int total = plan.transactions.size();
        check(total >= 500 && total <= 750, "Expected 500-750 transactions, got " + total);

        Set<String> keys = new HashSet<>();
        boolean hasOld = false;
        boolean hasMid = false;
        boolean hasRecent = false;
        Set<String> statuses = new HashSet<>();

        for (PlannedTransaction tx : plan.transactions) {
            check(keys.add(tx.idempotencyKey()), "Duplicate idempotency key: " + tx.idempotencyKey());
            check(tx.idempotencyKey().startsWith(DemoDataSeeder.DEMO_IDEMPOTENCY_PREFIX),
                    "Key missing demo25 prefix: " + tx.idempotencyKey());
            check(tx.amount().compareTo(BigDecimal.ZERO) > 0, "Non-positive tx amount");
            statuses.add(tx.status());
            if (tx.timestamp().isBefore(now.minusDays(40))) hasOld = true;
            else if (tx.timestamp().isBefore(now.minusDays(15))) hasMid = true;
            else hasRecent = true;
        }
        check(hasOld && hasMid && hasRecent, "Transactions must span 30-60 days through current date");
        check(statuses.contains("SUCCESS") && statuses.contains("FAILED"),
                "Expected varied statuses including SUCCESS and FAILED");
    }

    private static void testBalanceReconciliation() {
        DemoDatasetPlan plan = DemoDataSeeder.buildDatasetPlan(LocalDateTime.now());
        BigDecimal[] recomputed = new BigDecimal[25];
        Arrays.fill(recomputed, BigDecimal.ZERO.setScale(2));

        for (PlannedTransaction tx : plan.transactions) {
            if (!"SUCCESS".equalsIgnoreCase(tx.status())) {
                continue;
            }
            if (tx.senderIndex() >= 0) {
                recomputed[tx.senderIndex()] = recomputed[tx.senderIndex()].subtract(tx.amount());
                check(recomputed[tx.senderIndex()].compareTo(BigDecimal.ZERO) >= 0,
                        "Intermediate negative balance for member " + tx.senderIndex());
            }
            if (tx.receiverIndex() >= 0) {
                recomputed[tx.receiverIndex()] = recomputed[tx.receiverIndex()].add(tx.amount());
            }
        }

        Set<BigDecimal> uniqueFinals = new HashSet<>();
        for (int i = 0; i < 25; i++) {
            check(recomputed[i].compareTo(plan.expectedBalances[i]) == 0,
                    "Balance mismatch for member " + i);
            check(uniqueFinals.add(recomputed[i]), "Duplicate final balance for member " + i);
        }
    }

    private static void testPeerTransfers() {
        DemoDatasetPlan plan = DemoDataSeeder.buildDatasetPlan(LocalDateTime.now());
        int[] sentCount = new int[25];
        int[] recvCount = new int[25];
        int transfers = 0;
        boolean foundAaravRahul = false;
        boolean foundPriyaSneha = false;
        boolean foundKarthikArjun = false;
        boolean foundDivyaNeha = false;
        boolean foundRohitAditya = false;

        for (PlannedTransaction tx : plan.transactions) {
            if (tx.type() == TransactionType.TRANSFER) {
                transfers++;
                check(tx.senderIndex() >= 0 && tx.receiverIndex() >= 0 && tx.senderIndex() != tx.receiverIndex(),
                        "Transfer must have distinct valid sender and receiver");
                sentCount[tx.senderIndex()]++;
                recvCount[tx.receiverIndex()]++;

                if (tx.senderIndex() == 0 && tx.receiverIndex() == 2 && tx.amount().compareTo(new BigDecimal("2500.00")) == 0)
                    foundAaravRahul = true;
                if (tx.senderIndex() == 3 && tx.receiverIndex() == 5 && tx.amount().compareTo(new BigDecimal("1200.00")) == 0)
                    foundPriyaSneha = true;
                if (tx.senderIndex() == 6 && tx.receiverIndex() == 4 && tx.amount().compareTo(new BigDecimal("3000.00")) == 0)
                    foundKarthikArjun = true;
                if (tx.senderIndex() == 7 && tx.receiverIndex() == 9 && tx.amount().compareTo(new BigDecimal("750.00")) == 0)
                    foundDivyaNeha = true;
                if (tx.senderIndex() == 8 && tx.receiverIndex() == 10 && tx.amount().compareTo(new BigDecimal("5000.00")) == 0)
                    foundRohitAditya = true;
            }
        }
        check(transfers == plan.totalTransfersCount && transfers >= 60, "Unexpected transfer count: " + transfers);
        for (int i = 0; i < 25; i++) {
            check(sentCount[i] > 0 && recvCount[i] > 0, "Member " + i + " missing sent or received transfers");
        }
        check(foundAaravRahul && foundPriyaSneha && foundKarthikArjun && foundDivyaNeha && foundRohitAditya,
                "Missing one of the 5 spotlight transfers");
    }

    private static void testCategoryClassifier() {
        DemoDatasetPlan plan = DemoDataSeeder.buildDatasetPlan(LocalDateTime.now());
        EnumSet<TransactionCategory> seen = EnumSet.noneOf(TransactionCategory.class);
        for (PlannedTransaction tx : plan.transactions) {
            TransactionCategory classified = TransactionCategoryClassifier.classify(tx.type(), tx.description());
            check(classified == tx.expectedCategory(),
                    "Misclassified '" + tx.description() + "': expected " + tx.expectedCategory() + ", got " + classified);
            seen.add(classified);
        }
        check(seen.contains(TransactionCategory.FOOD)
                && seen.contains(TransactionCategory.TRANSPORT)
                && seen.contains(TransactionCategory.SHOPPING)
                && seen.contains(TransactionCategory.BILLS)
                && seen.contains(TransactionCategory.EDUCATION)
                && seen.contains(TransactionCategory.PERSONAL)
                && seen.contains(TransactionCategory.ENTERTAINMENT)
                && seen.contains(TransactionCategory.TRANSFER)
                && seen.contains(TransactionCategory.DEPOSIT)
                && seen.contains(TransactionCategory.WITHDRAWAL),
                "Missing expected transaction categories in demo plan");
    }

    private static void testBudgetVariety() {
        LocalDateTime now = LocalDateTime.now();
        String currentPeriod = YearMonth.from(now).toString();
        DemoDatasetPlan plan = DemoDataSeeder.buildDatasetPlan(now);

        Map<String, BigDecimal> spendByMemberCat = new HashMap<>();
        for (PlannedTransaction tx : plan.transactions) {
            if ("SUCCESS".equalsIgnoreCase(tx.status()) && tx.senderIndex() >= 0
                    && YearMonth.from(tx.timestamp()).toString().equals(currentPeriod)
                    && tx.type() == TransactionType.EXPENSE) {
                String k = tx.senderIndex() + ":" + tx.expectedCategory().name();
                spendByMemberCat.merge(k, tx.amount(), BigDecimal::add);
            }
        }

        boolean sawUnder = false;
        boolean sawClose = false;
        boolean sawOver = false;
        for (PlannedBudget b : plan.budgets) {
            BigDecimal spent = spendByMemberCat.getOrDefault(b.memberIndex() + ":" + b.category().name(), BigDecimal.ZERO);
            if (spent.compareTo(BigDecimal.ZERO) > 0) {
                double pct = spent.doubleValue() / b.allocatedAmount().doubleValue() * 100.0;
                if (pct > 100.0) sawOver = true;
                else if (pct >= 80.0) sawClose = true;
                else sawUnder = true;
            }
        }
        check(sawUnder && sawClose && sawOver,
                "Budgets must demonstrate below (<80%), close (80-100%), and exceeded (>100%) spending states");
    }

    private static void testContactsRequestsAndChat() {
        DemoDatasetPlan plan = DemoDataSeeder.buildDatasetPlan(LocalDateTime.now());
        check(plan.contactPairs.size() == 125, "Expected 125 contact pairs (5 per member)");
        Set<String> reqStatuses = new HashSet<>();
        for (PlannedPaymentRequest pr : plan.paymentRequests) {
            check(pr.requesterIndex() != pr.payerIndex(), "Self payment request invalid");
            reqStatuses.add(pr.status());
        }
        check(reqStatuses.contains("PENDING") && reqStatuses.contains("PAID")
                && reqStatuses.contains("REJECTED") && reqStatuses.contains("EXPIRED"),
                "Payment requests must include PENDING, PAID, REJECTED, and EXPIRED");

        Set<String> chatStatuses = new HashSet<>();
        for (PlannedChat pc : plan.chats) {
            check(pc.senderIndex() != pc.receiverIndex(), "Self chat invalid");
            if (pc.isPaymentRequest()) chatStatuses.add(pc.requestStatus());
        }
        check(chatStatuses.contains("PENDING") && chatStatuses.contains("PAID") && chatStatuses.contains("CANCELLED"),
                "Chat payment requests must include PENDING, PAID, and CANCELLED");
    }

    private static void testSafeResetGuard() {
        boolean threw = false;
        try {
            DemoDataSeeder.resetDemoDataOnly(false);
        } catch (IllegalStateException expected) {
            threw = true;
        } catch (Exception other) {
            throw new RuntimeException("Unexpected exception: " + other.getMessage(), other);
        }
        check(threw, "Unconfirmed resetDemoDataOnly(false) must throw IllegalStateException");
    }

    private static void testUniqueAccountNumbers() {
        InMemoryDataStore store = InMemoryDataStore.getInstance();
        RegistrationService reg = new RegistrationService(store.getUserDao(), store.getAccountDao());
        String runTag = String.valueOf(System.nanoTime());
        Set<String> accts = new HashSet<>();
        for (int i = 0; i < 25; i++) {
            RegistrationService.Result r = reg.register(
                    "Fast User " + i, "fast." + runTag + "." + i + "@example.com",
                    null, "FinTrack@2026");
            check(r.success, "Fast registration failed at " + i + ": " + r.message);
            check(accts.add(r.accountNumber), "Duplicate account number generated in rapid registration: " + r.accountNumber);
        }
    }

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }
}
