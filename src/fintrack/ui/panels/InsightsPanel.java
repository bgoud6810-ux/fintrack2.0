package fintrack.ui.panels;

import fintrack.model.*;
import fintrack.service.AnalyticsService;
import fintrack.service.AnalyticsService.CashFlowSummary;
import fintrack.service.AuthService;
import fintrack.service.BudgetService;
import fintrack.service.BudgetService.CategoryBudgetStatus;
import fintrack.service.SecurityService;
import fintrack.service.SpendingAlertService;
import fintrack.service.SpendingAlertService.LimitStatus;
import fintrack.ui.MainFrame;
import fintrack.ui.UITheme;
import fintrack.ui.charts.*;
import fintrack.ui.components.PasswordVerificationDialog;
import fintrack.ui.components.RoundedButton;
import fintrack.ui.components.RoundedCard;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * INSIGHTS SECTION: Visual financial analytics, automated spending limits & alerts,
 * category budget tracking, smart saving suggestions, and interactive process diagrams.
 */
public class InsightsPanel extends JPanel {

    private final MainFrame mainFrame;
    private final AuthService authService;
    private final SpendingAlertService spendingAlertService;
    private final BudgetService budgetService;
    private final AnalyticsService analyticsService;
    private final SecurityService securityService;

    // Charts & Dynamic Panels
    private JPanel limitsContainer;
    private JPanel alertsContainer;
    private BarChartPanel dailyBarChart;
    private BarChartPanel weeklyBarChart;
    private DoughnutChartPanel categoryChart;
    private LineTrendChartPanel monthlyTrendChart;
    private IncomeExpenseComparisonPanel cashFlowComparisonPanel;
    private JPanel budgetListPanel;
    private JPanel suggestionsPanel;
    private ProcessDiagramPanel processDiagramPanel;

    public InsightsPanel(MainFrame mainFrame, AuthService authService, SpendingAlertService spendingAlertService,
                         BudgetService budgetService, AnalyticsService analyticsService, SecurityService securityService) {
        this.mainFrame = mainFrame;
        this.authService = authService;
        this.spendingAlertService = spendingAlertService;
        this.budgetService = budgetService;
        this.analyticsService = analyticsService;
        this.securityService = securityService;

        initUI();
    }

    private void initUI() {
        setLayout(new BorderLayout());
        setBackground(UITheme.BG_MAIN);

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(UITheme.BG_MAIN);
        content.setBorder(new EmptyBorder(24, 28, 24, 28));

        // 1. Header
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(UITheme.BG_MAIN);
        headerPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));

        JLabel titleLabel = new JLabel("Financial Insights & Spending Awareness");
        titleLabel.setFont(UITheme.FONT_TITLE);
        titleLabel.setForeground(UITheme.TEXT_PRIMARY);

        JLabel subtitleLabel = new JLabel("Real-time awareness of consumption spending, active limits, and saving recommendations.");
        subtitleLabel.setFont(UITheme.FONT_BODY);
        subtitleLabel.setForeground(UITheme.TEXT_SECONDARY);

        headerPanel.add(titleLabel, BorderLayout.NORTH);
        headerPanel.add(subtitleLabel, BorderLayout.SOUTH);

        // 2. SECTION 8.B: AUTOMATIC SPENDING LIMIT ALERTS (MANDATORY)
        JPanel limitsHeader = new JPanel(new BorderLayout());
        limitsHeader.setBackground(UITheme.BG_MAIN);
        limitsHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 35));

        JLabel limitsTitle = new JLabel("Automatic Spending Limits & Threshold Tracking");
        limitsTitle.setFont(UITheme.FONT_SUBTITLE);
        limitsTitle.setForeground(UITheme.TEXT_PRIMARY);

        RoundedButton configLimitBtn = RoundedButton.createPrimary("⚙ Configure Limits");
        configLimitBtn.setPreferredSize(new Dimension(145, 30));
        configLimitBtn.setCornerRadius(8);
        configLimitBtn.addActionListener(e -> openConfigureLimitsDialog());

        limitsHeader.add(limitsTitle, BorderLayout.WEST);
        limitsHeader.add(configLimitBtn, BorderLayout.EAST);

        limitsContainer = new JPanel(new GridLayout(1, 3, 16, 0));
        limitsContainer.setBackground(UITheme.BG_MAIN);
        limitsContainer.setMaximumSize(new Dimension(Integer.MAX_VALUE, 160));

        // Active Alerts Stream Box
        alertsContainer = new JPanel();
        alertsContainer.setLayout(new BoxLayout(alertsContainer, BoxLayout.Y_AXIS));
        alertsContainer.setBackground(UITheme.BG_MAIN);

        // 3. CASH FLOW COMPARISON PANEL (Income vs Outflow)
        cashFlowComparisonPanel = new IncomeExpenseComparisonPanel();
        cashFlowComparisonPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 150));

        // 4. CHARTS ROW 1: Daily Spending Bar Chart & Category Doughnut Chart
        JPanel chartsRow = new JPanel(new GridLayout(1, 2, 20, 0));
        chartsRow.setBackground(UITheme.BG_MAIN);
        chartsRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 260));

        RoundedCard dailyCard = new RoundedCard(16, UITheme.CARD_BG);
        dailyCard.setLayout(new BorderLayout());
        dailyCard.setBorder(new EmptyBorder(14, 16, 14, 16));
        JLabel dailyTitle = new JLabel("Daily Spending (Past 7 Days)");
        dailyTitle.setFont(UITheme.FONT_SECTION);
        dailyTitle.setForeground(UITheme.TEXT_PRIMARY);
        dailyBarChart = new BarChartPanel(null);
        dailyCard.add(dailyTitle, BorderLayout.NORTH);
        dailyCard.add(dailyBarChart, BorderLayout.CENTER);

        RoundedCard catCard = new RoundedCard(16, UITheme.CARD_BG);
        catCard.setLayout(new BorderLayout());
        catCard.setBorder(new EmptyBorder(14, 16, 14, 16));
        JLabel catTitle = new JLabel("Monthly Category Breakdown");
        catTitle.setFont(UITheme.FONT_SECTION);
        catTitle.setForeground(UITheme.TEXT_PRIMARY);
        categoryChart = new DoughnutChartPanel(null);
        catCard.add(catTitle, BorderLayout.NORTH);
        catCard.add(categoryChart, BorderLayout.CENTER);

        chartsRow.add(dailyCard);
        chartsRow.add(catCard);

        // 5. CHARTS ROW 2: Weekly Spending & Monthly Trend Line Chart
        JPanel secondChartsRow = new JPanel(new GridLayout(1, 2, 20, 0));
        secondChartsRow.setBackground(UITheme.BG_MAIN);
        secondChartsRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 260));

        RoundedCard weeklyCard = new RoundedCard(16, UITheme.CARD_BG);
        weeklyCard.setLayout(new BorderLayout());
        weeklyCard.setBorder(new EmptyBorder(14, 16, 14, 16));
        JLabel weeklyTitle = new JLabel("Weekly Spending (Past 4 Weeks)");
        weeklyTitle.setFont(UITheme.FONT_SECTION);
        weeklyTitle.setForeground(UITheme.TEXT_PRIMARY);
        weeklyBarChart = new BarChartPanel(null);
        weeklyBarChart.setBarColors(UITheme.ACCENT_TEAL, UITheme.SUCCESS_EMERALD);
        weeklyCard.add(weeklyTitle, BorderLayout.NORTH);
        weeklyCard.add(weeklyBarChart, BorderLayout.CENTER);

        RoundedCard trendCard = new RoundedCard(16, UITheme.CARD_BG);
        trendCard.setLayout(new BorderLayout());
        trendCard.setBorder(new EmptyBorder(14, 16, 14, 16));
        JLabel trendTitle = new JLabel("Monthly Spending Trend (Past 6 Months)");
        trendTitle.setFont(UITheme.FONT_SECTION);
        trendTitle.setForeground(UITheme.TEXT_PRIMARY);
        monthlyTrendChart = new LineTrendChartPanel(null);
        trendCard.add(trendTitle, BorderLayout.NORTH);
        trendCard.add(monthlyTrendChart, BorderLayout.CENTER);

        secondChartsRow.add(weeklyCard);
        secondChartsRow.add(trendCard);

        // 6. CATEGORY BUDGET TRACKING ROW
        RoundedCard budgetCard = new RoundedCard(16, UITheme.CARD_BG);
        budgetCard.setLayout(new BorderLayout());
        budgetCard.setBorder(new EmptyBorder(14, 16, 14, 16));
        budgetCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 220));
        JLabel budgetTitle = new JLabel("Category Budget Tracking");
        budgetTitle.setFont(UITheme.FONT_SECTION);
        budgetTitle.setForeground(UITheme.TEXT_PRIMARY);

        budgetListPanel = new JPanel();
        budgetListPanel.setLayout(new BoxLayout(budgetListPanel, BoxLayout.Y_AXIS));
        budgetListPanel.setBackground(UITheme.CARD_BG);
        JScrollPane budgetScroll = new JScrollPane(budgetListPanel);
        budgetScroll.setBorder(null);

        budgetCard.add(budgetTitle, BorderLayout.NORTH);
        budgetCard.add(budgetScroll, BorderLayout.CENTER);

        // 7. SMART SPENDING AWARENESS & SAVING SUGGESTIONS
        RoundedCard suggestionsCard = new RoundedCard(16, new Color(240, 249, 255));
        suggestionsCard.setLayout(new BorderLayout());
        suggestionsCard.setBorder(new EmptyBorder(16, 20, 16, 20));
        suggestionsCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 150));

        JLabel sugTitle = new JLabel("💡 Smart Spending Awareness & Savings Recommendations");
        sugTitle.setFont(UITheme.FONT_SECTION);
        sugTitle.setForeground(new Color(3, 105, 161));

        suggestionsPanel = new JPanel();
        suggestionsPanel.setLayout(new BoxLayout(suggestionsPanel, BoxLayout.Y_AXIS));
        suggestionsPanel.setOpaque(false);

        suggestionsCard.add(sugTitle, BorderLayout.NORTH);
        suggestionsCard.add(suggestionsPanel, BorderLayout.CENTER);

        // 8. PROCESS DIAGRAMS (Section 5.D)
        RoundedCard diagramCard = new RoundedCard(16, UITheme.CARD_BG);
        diagramCard.setLayout(new BorderLayout());
        diagramCard.setBorder(new EmptyBorder(16, 20, 16, 20));
        diagramCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 190));

        JPanel diagramTop = new JPanel(new BorderLayout());
        diagramTop.setOpaque(false);

        JLabel dHeader = new JLabel("Process & Architectural Flow Diagrams");
        dHeader.setFont(UITheme.FONT_SECTION);

        JPanel switchers = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        switchers.setOpaque(false);

        JButton flow1Btn = new JButton("Payment Flow");
        JButton flow2Btn = new JButton("Spending Awareness");
        JButton flow3Btn = new JButton("Architecture");

        flow1Btn.setFont(UITheme.FONT_SMALL_BOLD);
        flow2Btn.setFont(UITheme.FONT_SMALL_BOLD);
        flow3Btn.setFont(UITheme.FONT_SMALL_BOLD);

        flow1Btn.addActionListener(e -> processDiagramPanel.setDiagramType(ProcessDiagramPanel.DiagramType.PAYMENT_FLOW));
        flow2Btn.addActionListener(e -> processDiagramPanel.setDiagramType(ProcessDiagramPanel.DiagramType.SPENDING_AWARENESS));
        flow3Btn.addActionListener(e -> processDiagramPanel.setDiagramType(ProcessDiagramPanel.DiagramType.ARCHITECTURE));

        switchers.add(flow1Btn);
        switchers.add(flow2Btn);
        switchers.add(flow3Btn);

        diagramTop.add(dHeader, BorderLayout.WEST);
        diagramTop.add(switchers, BorderLayout.EAST);

        processDiagramPanel = new ProcessDiagramPanel();
        processDiagramPanel.setPreferredSize(new Dimension(600, 110));

        diagramCard.add(diagramTop, BorderLayout.NORTH);
        diagramCard.add(processDiagramPanel, BorderLayout.CENTER);

        // Assemble all sections into content
        content.add(headerPanel);
        content.add(Box.createVerticalStrut(18));
        content.add(limitsHeader);
        content.add(Box.createVerticalStrut(10));
        content.add(limitsContainer);
        content.add(Box.createVerticalStrut(12));
        content.add(alertsContainer);
        content.add(Box.createVerticalStrut(18));
        content.add(cashFlowComparisonPanel);
        content.add(Box.createVerticalStrut(18));
        content.add(chartsRow);
        content.add(Box.createVerticalStrut(18));
        content.add(secondChartsRow);
        content.add(Box.createVerticalStrut(18));
        content.add(budgetCard);
        content.add(Box.createVerticalStrut(18));
        content.add(suggestionsCard);
        content.add(Box.createVerticalStrut(18));
        content.add(diagramCard);

        JScrollPane scrollPane = new JScrollPane(content);
        scrollPane.setBorder(null);
        scrollPane.getVerticalScrollBar().setUnitIncrement(14);
        add(scrollPane, BorderLayout.CENTER);

        refreshData();
    }

    public void refreshData() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        // 1. Evaluate Spending Limits and populate Limit Cards
        spendingAlertService.evaluateLimits(user.getUserId());
        List<LimitStatus> statuses = spendingAlertService.getLimitStatuses(user.getUserId());

        limitsContainer.removeAll();
        for (LimitStatus status : statuses) {
            limitsContainer.add(createLimitStatusCard(status));
        }

        // 2. Active Alert Cards
        alertsContainer.removeAll();
        List<SpendingAlert> alerts = spendingAlertService.getAlertHistory(user.getUserId());
        int shown = 0;
        for (SpendingAlert a : alerts) {
            if (shown++ >= 3) break;
            alertsContainer.add(createAlertNotificationCard(a));
            alertsContainer.add(Box.createVerticalStrut(6));
        }

        // 3. Cash Flow Summary
        CashFlowSummary summary = analyticsService.getCashFlowSummary(user.getUserId());
        cashFlowComparisonPanel.setSummary(summary);

        // 4. Update Daily & Weekly Spending Bar Charts
        Map<String, BigDecimal> dailyData = analyticsService.getDailySpendingPast7Days(user.getUserId());
        dailyBarChart.setData(dailyData);

        Map<String, BigDecimal> weeklyData = analyticsService.getWeeklySpendingPast4Weeks(user.getUserId());
        weeklyBarChart.setData(weeklyData);

        // 5. Update Monthly Spending Trend Line Chart
        Map<String, BigDecimal> monthlyData = analyticsService.getMonthlySpendingTrend(user.getUserId());
        monthlyTrendChart.setTrendData(monthlyData);

        // 6. Update Category Doughnut Chart
        Map<TransactionCategory, BigDecimal> catData = analyticsService.getCategoryWiseSpending(user.getUserId());
        categoryChart.setCategoryData(catData);

        // 7. Update Budget Tracking List
        budgetListPanel.removeAll();
        List<CategoryBudgetStatus> budgetStatuses = budgetService.getMonthlyBudgetStatuses(user.getUserId());
        for (CategoryBudgetStatus bs : budgetStatuses) {
            budgetListPanel.add(createBudgetRow(bs));
            budgetListPanel.add(Box.createVerticalStrut(8));
        }
        if (budgetStatuses.isEmpty()) {
            JLabel noB = new JLabel("No category budgets set for this month.");
            noB.setFont(UITheme.FONT_SMALL);
            budgetListPanel.add(noB);
        }

        // 8. Update Smart Suggestions
        suggestionsPanel.removeAll();
        List<String> suggestions = analyticsService.generateSmartSuggestions(user.getUserId());
        for (String s : suggestions) {
            JLabel lbl = new JLabel("• " + s);
            lbl.setFont(UITheme.FONT_BODY);
            lbl.setForeground(UITheme.TEXT_PRIMARY);
            suggestionsPanel.add(lbl);
            suggestionsPanel.add(Box.createVerticalStrut(4));
        }

        revalidate();
        repaint();
    }

    private JPanel createLimitStatusCard(LimitStatus s) {
        RoundedCard card = new RoundedCard(14, UITheme.CARD_BG);
        card.setLayout(new BorderLayout());
        card.setBorder(new EmptyBorder(12, 14, 12, 14));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel typeLbl = new JLabel(s.getLimit().getLimitType().getDisplayName());
        typeLbl.setFont(UITheme.FONT_SMALL_BOLD);

        JLabel pctLbl = new JLabel(String.format("%.0f%% used", s.getPercentageUsed()));
        pctLbl.setFont(UITheme.FONT_SMALL_BOLD);
        if (s.getPercentageUsed() >= 100) {
            pctLbl.setForeground(UITheme.DANGER_ROSE);
        } else if (s.getPercentageUsed() >= 80) {
            pctLbl.setForeground(UITheme.WARNING_AMBER);
        } else {
            pctLbl.setForeground(UITheme.SUCCESS_EMERALD);
        }

        top.add(typeLbl, BorderLayout.WEST);
        top.add(pctLbl, BorderLayout.EAST);

        JPanel center = new JPanel(new GridLayout(2, 1, 0, 2));
        center.setOpaque(false);
        JLabel spentLbl = new JLabel("Spent: ₹" + s.getCurrentSpent() + " / ₹" + s.getLimit().getLimitAmount());
        spentLbl.setFont(UITheme.FONT_BODY_BOLD);
        JLabel remLbl = new JLabel("Remaining: ₹" + s.getRemainingAmount());
        remLbl.setFont(UITheme.FONT_SMALL);
        remLbl.setForeground(UITheme.TEXT_SECONDARY);
        center.add(spentLbl);
        center.add(remLbl);

        JProgressBar bar = new JProgressBar(0, 100);
        bar.setValue((int) Math.min(s.getPercentageUsed(), 100));
        bar.setPreferredSize(new Dimension(100, 8));
        bar.setForeground(s.getPercentageUsed() >= 100 ? UITheme.DANGER_ROSE :
                (s.getPercentageUsed() >= 80 ? UITheme.WARNING_AMBER : UITheme.PRIMARY_BLUE));

        card.add(top, BorderLayout.NORTH);
        card.add(center, BorderLayout.CENTER);
        card.add(bar, BorderLayout.SOUTH);

        return card;
    }

    private JPanel createAlertNotificationCard(SpendingAlert alert) {
        Color bg = alert.getThresholdPercent() >= 100 ? new Color(254, 242, 242) :
                (alert.getThresholdPercent() >= 80 ? new Color(255, 251, 235) : new Color(239, 246, 255));
        Color border = alert.getThresholdPercent() >= 100 ? UITheme.DANGER_ROSE :
                (alert.getThresholdPercent() >= 80 ? UITheme.WARNING_AMBER : UITheme.PRIMARY_BLUE);

        RoundedCard card = new RoundedCard(12, bg);
        card.setLayout(new BorderLayout(10, 0));
        card.setBorder(new EmptyBorder(8, 14, 8, 14));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 45));

        JLabel icon = new JLabel(alert.getThresholdPercent() >= 100 ? "🚨" : (alert.getThresholdPercent() >= 80 ? "⚠️" : "ℹ️"));
        icon.setFont(new Font("Segoe UI", Font.PLAIN, 18));

        JLabel msg = new JLabel(alert.getMessage());
        msg.setFont(UITheme.FONT_BODY_BOLD);
        msg.setForeground(border);

        JLabel time = new JLabel(alert.getTimestamp().format(DateTimeFormatter.ofPattern("hh:mm a")));
        time.setFont(UITheme.FONT_SMALL);
        time.setForeground(UITheme.TEXT_SECONDARY);

        card.add(icon, BorderLayout.WEST);
        card.add(msg, BorderLayout.CENTER);
        card.add(time, BorderLayout.EAST);

        return card;
    }

    private JPanel createBudgetRow(CategoryBudgetStatus bs) {
        JPanel row = new JPanel(new BorderLayout(8, 4));
        row.setOpaque(false);

        JLabel nameLbl = new JLabel(bs.getCategory().getDisplayName());
        nameLbl.setFont(UITheme.FONT_SMALL_BOLD);

        JLabel valLbl = new JLabel(String.format("₹%s / ₹%s (%.0f%%)", bs.getSpent(), bs.getAllocated(), bs.getPercentageUsed()));
        valLbl.setFont(UITheme.FONT_SMALL);
        valLbl.setForeground(UITheme.TEXT_SECONDARY);

        JProgressBar pBar = new JProgressBar(0, 100);
        pBar.setValue((int) Math.min(bs.getPercentageUsed(), 100));
        pBar.setPreferredSize(new Dimension(100, 6));
        pBar.setForeground(bs.getPercentageUsed() >= 100 ? UITheme.DANGER_ROSE : UITheme.PRIMARY_BLUE);

        row.add(nameLbl, BorderLayout.WEST);
        row.add(valLbl, BorderLayout.EAST);
        row.add(pBar, BorderLayout.SOUTH);

        return row;
    }

    // --- CONFIGURE LIMITS DIALOG (SECTION 15 PROTECTED) ---
    private void openConfigureLimitsDialog() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        SecurityToken token = PasswordVerificationDialog.prompt(
                SwingUtilities.getWindowAncestor(this), securityService, user.getUserId(), "UPDATE_LIMITS",
                "Password authorization is required to change spending limits."
        );

        if (token == null) {
            JOptionPane.showMessageDialog(this, "Authorization cancelled. Limits remain unchanged.", "Cancelled", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        if (!securityService.validateAndConsumeToken(token, user.getUserId(), "UPDATE_LIMITS")) {
            JOptionPane.showMessageDialog(this, "Security token invalid or expired.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        JTextField dailyField = new JTextField();
        JTextField weeklyField = new JTextField();
        JTextField monthlyField = new JTextField();

        Object[] fields = {
                "Configure New Limits:",
                "Daily Consumption Limit (₹):", dailyField,
                "Weekly Consumption Limit (₹):", weeklyField,
                "Monthly Consumption Limit (₹):", monthlyField
        };

        int res = JOptionPane.showConfirmDialog(this, fields, "Update Spending Limits", JOptionPane.OK_CANCEL_OPTION);
        if (res == JOptionPane.OK_OPTION) {
            try {
                if (!dailyField.getText().trim().isEmpty()) {
                    spendingAlertService.updateLimit(user.getUserId(), SpendingLimitType.DAILY, new BigDecimal(dailyField.getText().trim()));
                }
                if (!weeklyField.getText().trim().isEmpty()) {
                    spendingAlertService.updateLimit(user.getUserId(), SpendingLimitType.WEEKLY, new BigDecimal(weeklyField.getText().trim()));
                }
                if (!monthlyField.getText().trim().isEmpty()) {
                    spendingAlertService.updateLimit(user.getUserId(), SpendingLimitType.MONTHLY, new BigDecimal(monthlyField.getText().trim()));
                }
                refreshData();
                JOptionPane.showMessageDialog(this, "Spending limits successfully updated!", "Success", JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Invalid number entered: " + ex.getMessage(), "Input Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }
}
