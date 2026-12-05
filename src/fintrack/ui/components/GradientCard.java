package fintrack.ui.components;

import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;

/**
 * Beautiful gradient card with rounded corners, ideal for account balances and primary heroes.
 */
public class GradientCard extends JPanel {

    private final Color colorStart;
    private final Color colorEnd;
    private final int cornerRadius;

    public GradientCard(Color colorStart, Color colorEnd, int cornerRadius) {
        this.colorStart = colorStart;
        this.colorEnd = colorEnd;
        this.cornerRadius = cornerRadius;
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics g) {
        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;

        int width = getWidth();
        int height = getHeight();

        // Diagonal gradient
        GradientPaint paint = new GradientPaint(0, 0, colorStart, width, height, colorEnd);
        g2.setPaint(paint);
        g2.fillRoundRect(0, 0, width, height, cornerRadius, cornerRadius);

        // Subtle highlight line on top
        g2.setColor(new Color(255, 255, 255, 40));
        g2.drawRoundRect(1, 1, width - 2, height - 2, cornerRadius, cornerRadius);

        super.paintComponent(g);
    }
}

