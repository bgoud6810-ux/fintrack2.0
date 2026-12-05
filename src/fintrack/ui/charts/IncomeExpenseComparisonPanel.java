package fintrack.ui.charts;

import fintrack.service.AnalyticsService.CashFlowSummary;
import fintrack.ui.UITheme;
import fintrack.ui.components.RoundedCard;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Visual Cash Flow Analysis component comparing Inflows, Outflows, and Net Savings.
 */
public class IncomeExpenseComparisonPanel extends RoundedCard {

    private CashFlowSummary summary;

    private JLabel incomeValue;
    private JLabel expenseValue;
    private JLabel netValue;
    private JLabel savingsRateLabel;
    private JProgressBar flowRatioBar;

    public IncomeExpenseComparisonPanel() {
        super(16, UITheme.CARD_BG);
        initUI();
    }

    private void initUI() {
        setLayout(new BorderLayout());
        setBorder(new EmptyBorder(14, 18, 14, 18));

        JLabel title = new JLabel("Income vs Outflow Cash Comparison");
        title.setFont(UITheme.FONT_SECTION);
        title.setForeground(UITheme.TEXT_PRIMARY);

        JPanel metricsGrid = new JPanel(new GridLayout(1, 3, 14, 0));
        metricsGrid.setOpaque(false);
        metricsGrid.setBorder(new EmptyBorder(12, 0, 12, 0));

        // Income Box
        JPanel inBox = createMetricBox("Total Inflow", "₹ 0.00", UITheme.SUCCESS_EMERALD);
        incomeValue = (JLabel) inBox.getComponent(1);

        // Expense Box
        JPanel outBox = createMetricBox("Total Outflow", "₹ 0.00", UITheme.DANGER_ROSE);
        expenseValue = (JLabel) outBox.getComponent(1);

        // Net Savings Box
        JPanel netBox = createMetricBox("Net Balance Gain", "₹ 0.00", UITheme.PRIMARY_BLUE);
        netValue = (JLabel) netBox.getComponent(1);

        metricsGrid.add(inBox);
        metricsGrid.add(outBox);
        metricsGrid.add(netBox);

        // Ratio Bar Panel
        JPanel barPanel = new JPanel(new BorderLayout(0, 4));
        barPanel.setOpaque(false);

        savingsRateLabel = new JLabel("Savings Rate: 0%");
        savingsRateLabel.setFont(UITheme.FONT_SMALL_BOLD);
        savingsRateLabel.setForeground(UITheme.TEXT_SECONDARY);

        flowRatioBar = new JProgressBar(0, 100);
        flowRatioBar.setValue(50);
        flowRatioBar.setPreferredSize(new Dimension(100, 8));
        flowRatioBar.setForeground(UITheme.SUCCESS_EMERALD);
        flowRatioBar.setBackground(new Color(254, 226, 226));

        barPanel.add(savingsRateLabel, BorderLayout.NORTH);
        barPanel.add(flowRatioBar, BorderLayout.CENTER);

        add(title, BorderLayout.NORTH);
        add(metricsGrid, BorderLayout.CENTER);
        add(barPanel, BorderLayout.SOUTH);
    }

    private JPanel createMetricBox(String label, String value, Color valueColor) {
        JPanel p = new JPanel(new GridLayout(2, 1, 0, 2));
        p.setOpaque(false);

        JLabel lbl = new JLabel(label);
        lbl.setFont(UITheme.FONT_SMALL);
        lbl.setForeground(UITheme.TEXT_SECONDARY);

        JLabel val = new JLabel(value);
        val.setFont(UITheme.FONT_AMOUNT_MEDIUM);
        val.setForeground(valueColor);

        p.add(lbl);
        p.add(val);
        return p;
    }

    public void setSummary(CashFlowSummary summary) {
        this.summary = summary;
        if (summary == null) return;

        incomeValue.setText("₹ " + summary.getTotalIncome().toPlainString());
        expenseValue.setText("₹ " + summary.getTotalExpense().toPlainString());

        BigDecimal net = summary.getNetSavings();
        if (net.compareTo(BigDecimal.ZERO) >= 0) {
            netValue.setText("+ ₹ " + net.toPlainString());
            netValue.setForeground(UITheme.SUCCESS_EMERALD);
        } else {
            netValue.setText("- ₹ " + net.abs().toPlainString());
            netValue.setForeground(UITheme.DANGER_ROSE);
        }

        // Calculate Savings Rate %
        if (summary.getTotalIncome().compareTo(BigDecimal.ZERO) > 0) {
            double rate = net.divide(summary.getTotalIncome(), 4, RoundingMode.HALF_UP).doubleValue() * 100.0;
            if (rate < 0) rate = 0;
            savingsRateLabel.setText(String.format("Cash Retention / Savings Rate: %.1f%%", rate));
            flowRatioBar.setValue((int) Math.min(rate, 100));
        } else {
            savingsRateLabel.setText("Savings Rate: 0%");
            flowRatioBar.setValue(0);
        }
    }
}

