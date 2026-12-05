package fintrack.service;

import fintrack.dao.TransactionDao;
import fintrack.model.Transaction;
import fintrack.model.TransactionCategory;
import fintrack.model.TransactionType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Aggregates real transaction data for financial visualizations,
 * charts, category distributions, and smart spending insights.
 */
public class AnalyticsService {

    private final TransactionDao transactionDao;

    public AnalyticsService(TransactionDao transactionDao) {
        this.transactionDao = transactionDao;
    }

    // --- 1. DAILY SPENDING (Past 7 Days) ---
    public Map<String, BigDecimal> getDailySpendingPast7Days(String userId) {
        Map<String, BigDecimal> dailyMap = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();

        // Initialize past 7 days with zero
        DateTimeFormatter keyFormat = DateTimeFormatter.ofPattern("EEE (dd)");
        for (int i = 6; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            dailyMap.put(d.format(keyFormat), BigDecimal.ZERO);
        }

        List<Transaction> userTxs = transactionDao.findByUserId(userId);
        for (Transaction t : userTxs) {
            if (!isSuccessful(t)) continue;
            if (Objects.equals(userId, t.getSenderUserId()) && t.isConsumptionExpense()) {
                LocalDate txDate = t.getTimestamp().toLocalDate();
                if (!txDate.isBefore(today.minusDays(6)) && !txDate.isAfter(today)) {
                    String key = txDate.format(keyFormat);
                    dailyMap.put(key, dailyMap.getOrDefault(key, BigDecimal.ZERO).add(t.getAmount()));
                }
            }
        }

        return dailyMap;
    }

    // --- 2. WEEKLY SPENDING (Past 4 Weeks) ---
    public Map<String, BigDecimal> getWeeklySpendingPast4Weeks(String userId) {
        Map<String, BigDecimal> weeklyMap = new LinkedHashMap<>();
        weeklyMap.put("3 Wks Ago", BigDecimal.ZERO);
        weeklyMap.put("2 Wks Ago", BigDecimal.ZERO);
        weeklyMap.put("Last Week", BigDecimal.ZERO);
        weeklyMap.put("This Week", BigDecimal.ZERO);

        LocalDate now = LocalDate.now();
        List<Transaction> userTxs = transactionDao.findByUserId(userId);

        for (Transaction t : userTxs) {
            if (!isSuccessful(t)) continue;
            if (Objects.equals(userId, t.getSenderUserId()) && t.isConsumptionExpense()) {
                long daysAgo = java.time.temporal.ChronoUnit.DAYS.between(t.getTimestamp().toLocalDate(), now);
                if (daysAgo >= 0 && daysAgo < 7) {
                    weeklyMap.put("This Week", weeklyMap.get("This Week").add(t.getAmount()));
                } else if (daysAgo >= 7 && daysAgo < 14) {
                    weeklyMap.put("Last Week", weeklyMap.get("Last Week").add(t.getAmount()));
                } else if (daysAgo >= 14 && daysAgo < 21) {
                    weeklyMap.put("2 Wks Ago", weeklyMap.get("2 Wks Ago").add(t.getAmount()));
                } else if (daysAgo >= 21 && daysAgo < 28) {
                    weeklyMap.put("3 Wks Ago", weeklyMap.get("3 Wks Ago").add(t.getAmount()));
                }
            }
        }

        return weeklyMap;
    }

    // --- 2.5 MONTHLY SPENDING TREND (Past 6 Months) ---
    public Map<String, BigDecimal> getMonthlySpendingTrend(String userId) {
        Map<String, BigDecimal> trendMap = new LinkedHashMap<>();
        LocalDate now = LocalDate.now();
        DateTimeFormatter monthFmt = DateTimeFormatter.ofPattern("MMM yyyy");

        // Initialize past 6 months
        for (int i = 5; i >= 0; i--) {
            LocalDate m = now.minusMonths(i);
            trendMap.put(m.format(monthFmt), BigDecimal.ZERO);
        }

        List<Transaction> userTxs = transactionDao.findByUserId(userId);
        for (Transaction t : userTxs) {
            if (!isSuccessful(t)) continue;
            if (Objects.equals(userId, t.getSenderUserId()) && t.isConsumptionExpense()) {
                String mKey = t.getTimestamp().format(monthFmt);
                if (trendMap.containsKey(mKey)) {
                    trendMap.put(mKey, trendMap.get(mKey).add(t.getAmount()));
                }
            }
        }

        return trendMap;
    }

    // --- 3. CATEGORY DISTRIBUTION (Current Month) ---
    public Map<TransactionCategory, BigDecimal> getCategoryWiseSpending(String userId) {
        Map<TransactionCategory, BigDecimal> catMap = new EnumMap<>(TransactionCategory.class);
        LocalDate startOfMonth = LocalDate.now().withDayOfMonth(1);

        for (Transaction t : transactionDao.findByUserId(userId)) {
            if (!isSuccessful(t)) continue;
            if (Objects.equals(userId, t.getSenderUserId()) && t.isConsumptionExpense()) {
                if (!t.getTimestamp().toLocalDate().isBefore(startOfMonth)) {
                    catMap.put(t.getCategory(), catMap.getOrDefault(t.getCategory(), BigDecimal.ZERO).add(t.getAmount()));
                }
            }
        }

        return catMap;
    }

    // --- 4. INCOME VS EXPENSE COMPARISON ---
    public static class CashFlowSummary {
        private final BigDecimal totalIncome;
        private final BigDecimal totalExpense;
        private final BigDecimal netSavings;

        public CashFlowSummary(BigDecimal totalIncome, BigDecimal totalExpense) {
            this.totalIncome = totalIncome;
            this.totalExpense = totalExpense;
            this.netSavings = totalIncome.subtract(totalExpense);
        }

        public BigDecimal getTotalIncome() {
            return totalIncome;
        }

        public BigDecimal getTotalExpense() {
            return totalExpense;
        }

        public BigDecimal getNetSavings() {
            return netSavings;
        }
    }

    public CashFlowSummary getCashFlowSummary(String userId) {
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;

        for (Transaction t : transactionDao.findByUserId(userId)) {
            if (!isSuccessful(t)) continue;
            // Income includes Deposits, Received money, and incoming Transfers
            if (Objects.equals(userId, t.getReceiverUserId()) &&
                    (t.getType() == TransactionType.DEPOSIT || t.getType() == TransactionType.RECEIVED
                            || (t.getType() == TransactionType.TRANSFER && !Objects.equals(userId, t.getSenderUserId())))) {
                income = income.add(t.getAmount());
            }
            // Outflows include Consumption Expenses, Withdrawals, and Transfers sent
            if (Objects.equals(userId, t.getSenderUserId()) &&
                    (t.getType() == TransactionType.EXPENSE || t.getType() == TransactionType.TRANSFER
                            || t.getType() == TransactionType.WITHDRAWAL)) {
                expense = expense.add(t.getAmount());
            }
        }

        return new CashFlowSummary(income, expense);
    }

    // --- 5. FREQUENT SMALL PURCHASE ANALYSIS ---
    public static class SmallPurchaseAnalysis {
        private final int count;
        private final BigDecimal totalSpent;

        public SmallPurchaseAnalysis(int count, BigDecimal totalSpent) {
            this.count = count;
            this.totalSpent = totalSpent;
        }

        public int getCount() {
            return count;
        }

        public BigDecimal getTotalSpent() {
            return totalSpent;
        }
    }

    public SmallPurchaseAnalysis getSmallPurchases(String userId, BigDecimal threshold) {
        int count = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (Transaction t : transactionDao.findByUserId(userId)) {
            if (!isSuccessful(t)) continue;
            if (Objects.equals(userId, t.getSenderUserId()) && t.isConsumptionExpense()) {
                if (t.getAmount().compareTo(threshold) <= 0) {
                    count++;
                    total = total.add(t.getAmount());
                }
            }
        }
        return new SmallPurchaseAnalysis(count, total);
    }

    // --- 6. SMART SPENDING SUGGESTIONS ---
    public List<String> generateSmartSuggestions(String userId) {
        List<String> suggestions = new ArrayList<>();
        LocalDate today = LocalDate.now();

        // Calculate today's spending
        BigDecimal todaySpent = transactionDao.findByUserId(userId).stream()
                .filter(AnalyticsService::isSuccessful)
                .filter(t -> Objects.equals(userId, t.getSenderUserId()) && t.isConsumptionExpense())
                .filter(t -> t.getTimestamp().toLocalDate().isEqual(today))
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        suggestions.add("Today's spending: ₹" + todaySpent + ". Keeping track of daily expenses builds long-term wealth.");

        // Small purchase awareness
        SmallPurchaseAnalysis small = getSmallPurchases(userId, new BigDecimal("500.00"));
        if (small.getCount() > 0) {
            suggestions.add("Micro-spending alert: " + small.getCount() + " small purchases (under ₹500) added up to ₹" + small.getTotalSpent() + " recently.");
        }

        // Top category analysis
        Map<TransactionCategory, BigDecimal> catMap = getCategoryWiseSpending(userId);
        if (!catMap.isEmpty()) {
            TransactionCategory topCat = Collections.max(catMap.entrySet(), Map.Entry.comparingByValue()).getKey();
            suggestions.add("Category Insight: '" + topCat.getDisplayName() + "' represents your largest expense this month (₹" + catMap.get(topCat) + "). Consider setting a budget limit.");
        }

        suggestions.add("Smart Savings: Setting aside just 15% of your income into an automated reserve can increase your safety net by ₹3,000+ each month.");

        return suggestions;
    }

    private static boolean isSuccessful(Transaction t) {
        return t != null && (t.getStatus() == null || "SUCCESS".equalsIgnoreCase(t.getStatus()));
    }
}

