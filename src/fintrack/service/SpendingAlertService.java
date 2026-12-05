package fintrack.service;

import fintrack.dao.SpendingLimitDao;
import fintrack.dao.TransactionDao;
import fintrack.model.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Section 8.B Automatic Spending Limit Alerts Service.
 * Continuously computes genuine consumption spending against Daily, Weekly,
 * and Monthly thresholds and generates deduplicated warnings.
 */
public class SpendingAlertService {

    private final SpendingLimitDao spendingLimitDao;
    private final TransactionDao transactionDao;

    public SpendingAlertService(SpendingLimitDao spendingLimitDao, TransactionDao transactionDao) {
        this.spendingLimitDao = spendingLimitDao;
        this.transactionDao = transactionDao;
    }

    public static class LimitStatus {
        private final SpendingLimit limit;
        private final BigDecimal currentSpent;
        private final BigDecimal remainingAmount;
        private final double percentageUsed;
        private final String periodLabel;

        public LimitStatus(SpendingLimit limit, BigDecimal currentSpent, BigDecimal remainingAmount, double percentageUsed, String periodLabel) {
            this.limit = limit;
            this.currentSpent = currentSpent;
            this.remainingAmount = remainingAmount;
            this.percentageUsed = percentageUsed;
            this.periodLabel = periodLabel;
        }

        public SpendingLimit getLimit() {
            return limit;
        }

        public BigDecimal getCurrentSpent() {
            return currentSpent;
        }

        public BigDecimal getRemainingAmount() {
            return remainingAmount;
        }

        public double getPercentageUsed() {
            return percentageUsed;
        }

        public String getPeriodLabel() {
            return periodLabel;
        }
    }

    /**
     * Calculates genuine consumption spending for a given user within a date/time range.
     * Note: Transfers, deposits, and cash withdrawals are strictly excluded!
     */
    public BigDecimal calculateConsumptionSpending(String userId, LocalDateTime start, LocalDateTime end) {
        return transactionDao.findByUserId(userId).stream()
                .filter(t -> t.getStatus() == null || "SUCCESS".equalsIgnoreCase(t.getStatus()))
                .filter(t -> Objects.equals(userId, t.getSenderUserId()))
                .filter(Transaction::isConsumptionExpense) // ONLY EXPENSE!
                .filter(t -> !t.getTimestamp().isBefore(start) && !t.getTimestamp().isAfter(end))
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Checks if an upcoming payment will breach or exceed the user's spending limits.
     * Returns an alert message if a threshold or limit will be crossed.
     */
    public Optional<String> checkPrePaymentLimitWarning(String userId, BigDecimal amount, boolean isConsumptionExpense) {
        if (!isConsumptionExpense || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return Optional.empty();
        }

        LocalDateTime now = LocalDateTime.now();
        List<SpendingLimit> limits = spendingLimitDao.findByUserId(userId);

        for (SpendingLimit limit : limits) {
            LocalDateTime start;
            if (limit.getLimitType() == SpendingLimitType.DAILY) {
                start = now.toLocalDate().atStartOfDay();
            } else if (limit.getLimitType() == SpendingLimitType.WEEKLY) {
                start = now.toLocalDate().with(java.time.DayOfWeek.MONDAY).atStartOfDay();
            } else {
                start = now.toLocalDate().withDayOfMonth(1).atStartOfDay();
            }

            BigDecimal currentSpent = calculateConsumptionSpending(userId, start, now);
            BigDecimal projectedSpent = currentSpent.add(amount);
            BigDecimal limitAmount = limit.getLimitAmount();

            if (limitAmount.compareTo(BigDecimal.ZERO) <= 0) continue;

            if (projectedSpent.compareTo(limitAmount) > 0) {
                BigDecimal excess = projectedSpent.subtract(limitAmount);
                return Optional.of("Your " + limit.getLimitType().getDisplayName().toLowerCase() +
                        " of ₹" + limitAmount + " will be EXCEEDED by ₹" + excess +
                        " (Current: ₹" + currentSpent + ", New Total: ₹" + projectedSpent + ").");
            } else if (projectedSpent.compareTo(limitAmount.multiply(new BigDecimal("0.80"))) >= 0) {
                double pct = projectedSpent.divide(limitAmount, 4, RoundingMode.HALF_UP).doubleValue() * 100.0;
                return Optional.of("Spending Warning: This payment will bring your " +
                        limit.getLimitType().getDisplayName().toLowerCase() +
                        " usage to " + (int) pct + "% (₹" + projectedSpent + " / ₹" + limitAmount + ").");
            }
        }

        return Optional.empty();
    }

    /**
     * Evaluates limits and generates alerts if thresholds are breached.
     * Returns any newly generated alerts.
     */
    public synchronized List<SpendingAlert> evaluateLimits(String userId) {
        List<SpendingAlert> newAlerts = new ArrayList<>();
        List<SpendingLimit> limits = spendingLimitDao.findByUserId(userId);
        LocalDateTime now = LocalDateTime.now();

        for (SpendingLimit limit : limits) {
            LocalDateTime start;
            String periodKey;

            if (limit.getLimitType() == SpendingLimitType.DAILY) {
                start = now.toLocalDate().atStartOfDay();
                periodKey = now.format(DateTimeFormatter.ISO_LOCAL_DATE);
            } else if (limit.getLimitType() == SpendingLimitType.WEEKLY) {
                start = now.toLocalDate().with(java.time.DayOfWeek.MONDAY).atStartOfDay();
                int week = now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
                periodKey = now.getYear() + "-W" + (week < 10 ? "0" + week : week);
            } else { // MONTHLY
                start = now.toLocalDate().withDayOfMonth(1).atStartOfDay();
                periodKey = now.format(DateTimeFormatter.ofPattern("yyyy-MM"));
            }

            BigDecimal spent = calculateConsumptionSpending(userId, start, now);
            BigDecimal limitAmount = limit.getLimitAmount();

            if (limitAmount.compareTo(BigDecimal.ZERO) <= 0) continue;

            double ratio = spent.divide(limitAmount, 4, RoundingMode.HALF_UP).doubleValue();
            int percent = (int) (ratio * 100);

            // Check 50%
            if (percent >= 50 && percent < 80) {
                triggerAlert(userId, limit.getLimitType(), 50, spent, limitAmount,
                        "You have reached 50% of your " + limit.getLimitType().getDisplayName().toLowerCase() + " (₹" + spent + " / ₹" + limitAmount + ").",
                        periodKey, newAlerts);
            }
            // Check 80%
            if (percent >= 80 && percent < 100) {
                triggerAlert(userId, limit.getLimitType(), 80, spent, limitAmount,
                        "Spending Warning: You have used " + percent + "% of your " + limit.getLimitType().getDisplayName().toLowerCase() + ".",
                        periodKey, newAlerts);
            }
            // Check 100%
            if (percent >= 100) {
                if (percent == 100) {
                    triggerAlert(userId, limit.getLimitType(), 100, spent, limitAmount,
                            "Limit Reached: You have reached 100% of your " + limit.getLimitType().getDisplayName().toLowerCase() + " (₹" + limitAmount + ").",
                            periodKey, newAlerts);
                } else {
                    BigDecimal excess = spent.subtract(limitAmount);
                    triggerAlert(userId, limit.getLimitType(), 101, spent, limitAmount,
                            "Your " + limit.getLimitType().getDisplayName().toLowerCase() + " has been exceeded by ₹" + excess + "!",
                            periodKey, newAlerts);
                }
            }
        }

        return newAlerts;
    }

    private void triggerAlert(String userId, SpendingLimitType type, int threshold, BigDecimal spent,
                              BigDecimal limit, String msg, String periodKey, List<SpendingAlert> newAlerts) {
        if (!spendingLimitDao.hasAlertBeenIssued(userId, type, threshold, periodKey)) {
            SpendingAlert alert = new SpendingAlert(
                    UUID.randomUUID().toString(), userId, type, threshold,
                    spent, limit, msg, LocalDateTime.now(), periodKey
            );
            spendingLimitDao.saveAlert(alert);
            newAlerts.add(alert);
        }
    }

    public List<LimitStatus> getLimitStatuses(String userId) {
        List<SpendingLimit> limits = spendingLimitDao.findByUserId(userId);
        LocalDateTime now = LocalDateTime.now();
        List<LimitStatus> statuses = new ArrayList<>();

        for (SpendingLimit limit : limits) {
            LocalDateTime start;
            String label;

            if (limit.getLimitType() == SpendingLimitType.DAILY) {
                start = now.toLocalDate().atStartOfDay();
                label = "Today";
            } else if (limit.getLimitType() == SpendingLimitType.WEEKLY) {
                start = now.toLocalDate().with(java.time.DayOfWeek.MONDAY).atStartOfDay();
                label = "This Week";
            } else {
                start = now.toLocalDate().withDayOfMonth(1).atStartOfDay();
                label = "This Month";
            }

            BigDecimal spent = calculateConsumptionSpending(userId, start, now);
            BigDecimal remaining = limit.getLimitAmount().subtract(spent);
            if (remaining.compareTo(BigDecimal.ZERO) < 0) remaining = BigDecimal.ZERO;

            double pct = 0;
            if (limit.getLimitAmount().compareTo(BigDecimal.ZERO) > 0) {
                pct = spent.divide(limit.getLimitAmount(), 4, RoundingMode.HALF_UP).doubleValue() * 100.0;
            }

            statuses.add(new LimitStatus(limit, spent, remaining, pct, label));
        }

        return statuses;
    }

    public List<SpendingAlert> getAlertHistory(String userId) {
        return spendingLimitDao.findAlertsByUserId(userId);
    }

    public void updateLimit(String userId, SpendingLimitType type, BigDecimal newAmount) {
        Optional<SpendingLimit> existing = spendingLimitDao.findByUserIdAndType(userId, type);
        if (existing.isPresent()) {
            SpendingLimit limit = existing.get();
            limit.setLimitAmount(newAmount);
            spendingLimitDao.update(limit);
        } else {
            SpendingLimit limit = new SpendingLimit(UUID.randomUUID().toString(), userId, type, newAmount);
            spendingLimitDao.save(limit);
        }
    }
}

