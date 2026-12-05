package fintrack.ui.charts;

import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Path2D;
import java.math.BigDecimal;
import java.util.Map;

/**
 * Custom Swing Line Trend Chart component for Monthly spending trajectory.
 */
public class LineTrendChartPanel extends JPanel {

    private Map<String, BigDecimal> trendData;
    private Color lineColor = UITheme.PRIMARY_BLUE;
    private Color fillColor = new Color(37, 99, 235, 35);

    public LineTrendChartPanel(Map<String, BigDecimal> trendData) {
        this.trendData = trendData;
        setOpaque(false);
    }

    public void setTrendData(Map<String, BigDecimal> trendData) {
        this.trendData = trendData;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (trendData == null || trendData.isEmpty()) return;

        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;

        int width = getWidth();
        int height = getHeight();

        int padLeft = 45;
        int padBottom = 35;
        int padTop = 20;
        int padRight = 25;

        int chartWidth = width - padLeft - padRight;
        int chartHeight = height - padTop - padBottom;

        // Max value
        BigDecimal maxVal = BigDecimal.valueOf(500);
        for (BigDecimal val : trendData.values()) {
            if (val.compareTo(maxVal) > 0) {
                maxVal = val;
            }
        }
        double max = Math.ceil(maxVal.doubleValue() / 1000.0) * 1000.0;
        if (max <= 0) max = 2000.0;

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

        int count = trendData.size();
        if (count < 2) return;

        int[] xCoords = new int[count];
        int[] yCoords = new int[count];
        String[] labels = new String[count];
        double[] values = new double[count];

        int idx = 0;
        double step = (double) chartWidth / (count - 1);
        for (Map.Entry<String, BigDecimal> entry : trendData.entrySet()) {
            xCoords[idx] = (int) Math.round(padLeft + (idx * step));
            double v = entry.getValue().doubleValue();
            yCoords[idx] = padTop + chartHeight - (int) Math.round((v / max) * chartHeight);
            labels[idx] = entry.getKey();
            values[idx] = v;
            idx++;
        }

        // Fill area under line
        Path2D fillPath = new Path2D.Double();
        fillPath.moveTo(xCoords[0], padTop + chartHeight);
        for (int i = 0; i < count; i++) {
            fillPath.lineTo(xCoords[i], yCoords[i]);
        }
        fillPath.lineTo(xCoords[count - 1], padTop + chartHeight);
        fillPath.closePath();

        GradientPaint fillGradient = new GradientPaint(0, padTop, fillColor, 0, padTop + chartHeight, new Color(37, 99, 235, 5));
        g2.setPaint(fillGradient);
        g2.fill(fillPath);

        // Draw Line
        g2.setColor(lineColor);
        g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < count - 1; i++) {
            g2.drawLine(xCoords[i], yCoords[i], xCoords[i + 1], yCoords[i + 1]);
        }

        // Draw Data Points and Labels
        for (int i = 0; i < count; i++) {
            // Point outer
            g2.setColor(Color.WHITE);
            g2.fillOval(xCoords[i] - 5, yCoords[i] - 5, 10, 10);
            // Point inner
            g2.setColor(lineColor);
            g2.fillOval(xCoords[i] - 3, yCoords[i] - 3, 6, 6);

            // Value text on top
            if (values[i] > 0) {
                g2.setFont(UITheme.FONT_SMALL_BOLD);
                g2.setColor(UITheme.TEXT_PRIMARY);
                String valStr = "₹" + (int) values[i];
                int vw = g2.getFontMetrics().stringWidth(valStr);
                g2.drawString(valStr, xCoords[i] - (vw / 2), yCoords[i] - 8);
            }

            // Bottom Month label
            g2.setFont(UITheme.FONT_SMALL);
            g2.setColor(UITheme.TEXT_SECONDARY);
            int lw = g2.getFontMetrics().stringWidth(labels[i]);
            g2.drawString(labels[i], xCoords[i] - (lw / 2), height - 10);
        }
    }
}

