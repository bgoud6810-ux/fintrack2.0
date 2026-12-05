package fintrack.ui.charts;

import fintrack.model.TransactionCategory;
import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.math.BigDecimal;
import java.util.Map;

/**
 * Custom Swing Doughnut Chart for Category-wise spending breakdown.
 */
public class DoughnutChartPanel extends JPanel {

    private Map<TransactionCategory, BigDecimal> categoryData;

    public DoughnutChartPanel(Map<TransactionCategory, BigDecimal> categoryData) {
        this.categoryData = categoryData;
        setOpaque(false);
    }

    public void setCategoryData(Map<TransactionCategory, BigDecimal> categoryData) {
        this.categoryData = categoryData;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (categoryData == null || categoryData.isEmpty()) {
            drawEmptyState(g);
            return;
        }

        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;

        int width = getWidth();
        int height = getHeight();

        // Calculate total
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal val : categoryData.values()) {
            total = total.add(val);
        }

        if (total.compareTo(BigDecimal.ZERO) == 0) {
            drawEmptyState(g);
            return;
        }

        int chartSize = Math.min(width / 2, height - 30);
        int chartX = 20;
        int chartY = (height - chartSize) / 2;

        // Draw Arcs
        double currentAngle = 90.0;
        for (Map.Entry<TransactionCategory, BigDecimal> entry : categoryData.entrySet()) {
            double sliceVal = entry.getValue().doubleValue();
            if (sliceVal <= 0) continue;

            double angle = (sliceVal / total.doubleValue()) * 360.0;

            Color sliceColor = Color.decode(entry.getKey().getHexColor());
            g2.setColor(sliceColor);
            g2.fill(new Arc2D.Double(chartX, chartY, chartSize, chartSize, currentAngle, angle, Arc2D.PIE));

            currentAngle += angle;
        }

        // Draw Center Hole
        int holeSize = (int) (chartSize * 0.58);
        int holeX = chartX + (chartSize - holeSize) / 2;
        int holeY = chartY + (chartSize - holeSize) / 2;

        g2.setColor(UITheme.CARD_BG);
        g2.fillOval(holeX, holeY, holeSize, holeSize);

        // Center Text
        g2.setColor(UITheme.TEXT_SECONDARY);
        g2.setFont(UITheme.FONT_SMALL);
        String label = "Total Spent";
        int lw = g2.getFontMetrics().stringWidth(label);
        g2.drawString(label, holeX + (holeSize - lw) / 2, holeY + (holeSize / 2) - 4);

        g2.setColor(UITheme.TEXT_PRIMARY);
        g2.setFont(UITheme.FONT_SUBTITLE);
        String totalStr = "₹" + total.intValue();
        int tw = g2.getFontMetrics().stringWidth(totalStr);
        g2.drawString(totalStr, holeX + (holeSize - tw) / 2, holeY + (holeSize / 2) + 16);

        // Draw Legends on Right Side
        int legendX = chartX + chartSize + 25;
        int legendY = 25;
        int rowHeight = 22;

        g2.setFont(UITheme.FONT_SMALL);
        for (Map.Entry<TransactionCategory, BigDecimal> entry : categoryData.entrySet()) {
            if (entry.getValue().compareTo(BigDecimal.ZERO) <= 0) continue;

            double pct = (entry.getValue().doubleValue() / total.doubleValue()) * 100.0;
            Color dotColor = Color.decode(entry.getKey().getHexColor());

            // Dot
            g2.setColor(dotColor);
            g2.fillRoundRect(legendX, legendY + 3, 10, 10, 4, 4);

            // Name
            g2.setColor(UITheme.TEXT_PRIMARY);
            g2.drawString(entry.getKey().getDisplayName(), legendX + 16, legendY + 12);

            // Value & %
            g2.setColor(UITheme.TEXT_SECONDARY);
            String valStr = String.format("₹%d (%.1f%%)", entry.getValue().intValue(), pct);
            g2.drawString(valStr, legendX + 130, legendY + 12);

            legendY += rowHeight;
            if (legendY > height - 15) break;
        }
    }

    private void drawEmptyState(Graphics g) {
        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setColor(UITheme.TEXT_MUTED);
        g2.setFont(UITheme.FONT_BODY);
        String s = "No consumption expenses recorded for this period.";
        int w = g2.getFontMetrics().stringWidth(s);
        g2.drawString(s, (getWidth() - w) / 2, getHeight() / 2);
    }
}

