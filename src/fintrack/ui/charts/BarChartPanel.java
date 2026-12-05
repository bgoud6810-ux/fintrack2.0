package fintrack.ui.charts;

import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.util.Map;

/**
 * Custom Swing bar chart component for Daily and Weekly spending analytics.
 */
public class BarChartPanel extends JPanel {

    private Map<String, BigDecimal> data;
    private Color barColorStart = UITheme.PRIMARY_BLUE;
    private Color barColorEnd = UITheme.ACCENT_PURPLE;

    public BarChartPanel(Map<String, BigDecimal> data) {
        this.data = data;
        setOpaque(false);
    }

    public void setData(Map<String, BigDecimal> data) {
        this.data = data;
        repaint();
    }

    public void setBarColors(Color start, Color end) {
        this.barColorStart = start;
        this.barColorEnd = end;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (data == null || data.isEmpty()) return;

        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;

        int width = getWidth();
        int height = getHeight();

        int padLeft = 45;
        int padBottom = 35;
        int padTop = 20;
        int padRight = 20;

        int chartWidth = width - padLeft - padRight;
        int chartHeight = height - padTop - padBottom;

        // Find max value
        BigDecimal maxVal = BigDecimal.valueOf(100);
        for (BigDecimal val : data.values()) {
            if (val.compareTo(maxVal) > 0) {
                maxVal = val;
            }
        }
        // Round up maxVal for pleasant grid
        double max = Math.ceil(maxVal.doubleValue() / 500.0) * 500.0;
        if (max <= 0) max = 1000.0;

        // Draw horizontal grid lines
        g2.setFont(UITheme.FONT_SMALL);
        for (int i = 0; i <= 4; i++) {
            int y = padTop + chartHeight - (int) ((i / 4.0) * chartHeight);
            double gridVal = (i / 4.0) * max;

            g2.setColor(new Color(226, 232, 240));
            g2.drawLine(padLeft, y, width - padRight, y);

            g2.setColor(UITheme.TEXT_MUTED);
            g2.drawString("₹" + (int) gridVal, 4, y + 4);
        }

        // Draw bars
        int count = data.size();
        int slotWidth = chartWidth / count;
        int barWidth = Math.max(16, (int) (slotWidth * 0.45));

        int index = 0;
        for (Map.Entry<String, BigDecimal> entry : data.entrySet()) {
            double val = entry.getValue().doubleValue();
            int barHeight = (int) ((val / max) * chartHeight);

            int x = padLeft + (index * slotWidth) + ((slotWidth - barWidth) / 2);
            int y = padTop + chartHeight - barHeight;

            // Gradient Paint
            GradientPaint gp = new GradientPaint(x, y, barColorStart, x + barWidth, y + barHeight, barColorEnd);
            g2.setPaint(gp);
            g2.fillRoundRect(x, y, barWidth, barHeight, 8, 8);

            // Draw Value on top if positive
            if (val > 0) {
                g2.setColor(UITheme.TEXT_PRIMARY);
                g2.setFont(UITheme.FONT_SMALL_BOLD);
                String valStr = "₹" + (int) val;
                int strW = g2.getFontMetrics().stringWidth(valStr);
                g2.drawString(valStr, x + (barWidth - strW) / 2, Math.max(padTop - 2, y - 4));
            }

            // Draw Label at bottom
            g2.setColor(UITheme.TEXT_SECONDARY);
            g2.setFont(UITheme.FONT_SMALL);
            String label = entry.getKey();
            int strW = g2.getFontMetrics().stringWidth(label);
            g2.drawString(label, x + (barWidth - strW) / 2, height - 10);

            index++;
        }
    }
}

