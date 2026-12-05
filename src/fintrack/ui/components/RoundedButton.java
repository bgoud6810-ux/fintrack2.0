package fintrack.ui.components;

import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Modern fintech button with rounded corners, hover states, and smooth typography.
 */
public class RoundedButton extends JButton {

    private Color normalColor;
    private Color hoverColor;
    private Color pressedColor;
    private Color textColor;
    private int cornerRadius = 12;
    private boolean isHovered = false;
    private boolean isPressed = false;

    public RoundedButton(String text, Color normalColor, Color hoverColor, Color textColor) {
        super(text);
        this.normalColor = normalColor;
        this.hoverColor = hoverColor;
        this.pressedColor = hoverColor.darker();
        this.textColor = textColor;

        setFont(UITheme.FONT_BODY_BOLD);
        setForeground(textColor);
        setFocusPainted(false);
        setBorderPainted(false);
        setContentAreaFilled(false);
        setCursor(new Cursor(Cursor.HAND_CURSOR));

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (isEnabled()) {
                    isHovered = true;
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                isHovered = false;
                isPressed = false;
                repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (isEnabled()) {
                    isPressed = true;
                    repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                isPressed = false;
                repaint();
            }
        });
    }

    public static RoundedButton createPrimary(String text) {
        return new RoundedButton(text, UITheme.PRIMARY_BLUE, UITheme.PRIMARY_HOVER, Color.WHITE);
    }

    public static RoundedButton createSecondary(String text) {
        return new RoundedButton(text, new Color(241, 245, 249), new Color(226, 232, 240), UITheme.TEXT_PRIMARY);
    }

    public static RoundedButton createSuccess(String text) {
        return new RoundedButton(text, UITheme.SUCCESS_EMERALD, new Color(5, 150, 105), Color.WHITE);
    }

    public static RoundedButton createDanger(String text) {
        return new RoundedButton(text, UITheme.DANGER_ROSE, new Color(220, 38, 38), Color.WHITE);
    }

    public void setCornerRadius(int radius) {
        this.cornerRadius = radius;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;

        Color currentBg;
        if (!isEnabled()) {
            currentBg = new Color(203, 213, 225);
        } else if (isPressed) {
            currentBg = pressedColor;
        } else if (isHovered) {
            currentBg = hoverColor;
        } else {
            currentBg = normalColor;
        }

        g2.setColor(currentBg);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), cornerRadius, cornerRadius);

        super.paintComponent(g);
    }
}

