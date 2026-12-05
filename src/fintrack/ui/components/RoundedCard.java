package fintrack.ui.components;

import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;

/**
 * Reusable card panel with rounded corners, subtle border, and anti-aliased painting.
 */
public class RoundedCard extends JPanel {

    private int cornerRadius = 16;
    private Color backgroundColor = UITheme.CARD_BG;
    private Color borderColor = UITheme.CARD_BORDER;
    private boolean drawBorder = true;

    public RoundedCard() {
        setOpaque(false);
    }

    public RoundedCard(int cornerRadius, Color backgroundColor) {
        this.cornerRadius = cornerRadius;
        this.backgroundColor = backgroundColor;
        setOpaque(false);
    }

    public void setCornerRadius(int radius) {
        this.cornerRadius = radius;
        repaint();
    }

    public void setBackgroundColor(Color color) {
        this.backgroundColor = color;
        repaint();
    }

    public void setDrawBorder(boolean draw) {
        this.drawBorder = draw;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;

        int width = getWidth();
        int height = getHeight();

        // Draw card background
        g2.setColor(backgroundColor);
        g2.fillRoundRect(0, 0, width, height, cornerRadius, cornerRadius);

        // Draw border
        if (drawBorder) {
            g2.setColor(borderColor);
            g2.setStroke(new BasicStroke(1.2f));
            g2.drawRoundRect(0, 0, width - 1, height - 1, cornerRadius, cornerRadius);
        }

        super.paintComponent(g);
    }
}

