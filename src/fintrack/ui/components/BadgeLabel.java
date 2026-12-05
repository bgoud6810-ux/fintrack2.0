package fintrack.ui.components;

import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;

/**
 * Modern pill-shaped badge component for transaction statuses and categories.
 */
public class BadgeLabel extends JLabel {

    private final Color badgeBg;
    private final Color badgeText;

    public BadgeLabel(String text, Color badgeBg, Color badgeText) {
        super(text, SwingConstants.CENTER);
        this.badgeBg = badgeBg;
        this.badgeText = badgeText;

        setFont(UITheme.FONT_SMALL_BOLD);
        setForeground(badgeText);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
    }

    public static BadgeLabel forStatus(String status) {
        if ("SUCCESS".equalsIgnoreCase(status) || "PAID".equalsIgnoreCase(status)) {
            return new BadgeLabel(status, new Color(209, 250, 229), new Color(6, 95, 70));
        } else if ("PENDING".equalsIgnoreCase(status)) {
            return new BadgeLabel(status, new Color(254, 243, 199), new Color(146, 64, 14));
        } else {
            return new BadgeLabel(status, new Color(254, 226, 226), new Color(153, 27, 27));
        }
    }

    public static BadgeLabel forType(String type, boolean isExpense) {
        if (isExpense) {
            return new BadgeLabel("EXPENSE", new Color(254, 226, 226), new Color(220, 38, 38));
        } else if ("TRANSFER".equalsIgnoreCase(type)) {
            return new BadgeLabel("TRANSFER", new Color(237, 233, 254), new Color(109, 40, 217));
        } else if ("RECEIVED".equalsIgnoreCase(type)) {
            return new BadgeLabel("RECEIVED", new Color(209, 250, 229), new Color(5, 150, 105));
        } else if ("DEPOSIT".equalsIgnoreCase(type)) {
            return new BadgeLabel("DEPOSIT", new Color(224, 242, 254), new Color(3, 105, 161));
        } else {
            return new BadgeLabel(type, new Color(241, 245, 249), UITheme.TEXT_SECONDARY);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;

        g2.setColor(badgeBg);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());

        super.paintComponent(g);
    }
}

