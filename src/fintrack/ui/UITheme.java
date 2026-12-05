package fintrack.ui;

import java.awt.*;

/**
 * Centralized design system and color palette for FinTrack.
 * Premium fintech palette:
 *   - Primary Navy  : #111827
 *   - Emerald Green : #087F5B
 *   - White         : #FFFFFF
 *   - Background    : #F5F7FA
 *   - Light Borders : #E5E7EB
 * Typography: Segoe UI
 */
public class UITheme {

    // Primary Colors — Premium Fintech Palette
    public static final Color NAVY_PRIMARY = new Color(17, 24, 39);    // #111827 Primary Navy
    public static final Color EMERALD_GREEN = new Color(8, 127, 91);   // #087F5B Emerald Green
    public static final Color WHITE = new Color(255, 255, 255);        // #FFFFFF White
    public static final Color BG_MAIN = new Color(245, 247, 250);      // #F5F7FA Background
    public static final Color CARD_BORDER = new Color(229, 231, 235);  // #E5E7EB Light Border

    // Derived Semantic Colors
    public static final Color BG_DARK = NAVY_PRIMARY;
    public static final Color BG_SIDEBAR = NAVY_PRIMARY;
    public static final Color CARD_BG = WHITE;

    // Brand Gradients & Accents
    public static final Color PRIMARY_BLUE = NAVY_PRIMARY;   // Navy used for primary actions
    public static final Color PRIMARY_HOVER = new Color(31, 41, 55); // #1F2937 Navy Hover
    public static final Color ACCENT_PURPLE = new Color(124, 58, 237);   // #7C3AED Violet
    public static final Color ACCENT_EMERALD = EMERALD_GREEN;
    public static final Color ACCENT_EMERALD_HOVER = new Color(6, 95, 70); // #065F46
    public static final Color ACCENT_CYAN = new Color(6, 182, 212);   // #06B6D4 Cyan
    public static final Color ACCENT_TEAL = new Color(13, 148, 136);  // #0D9488 Teal
    public static final Color SUCCESS_EMERALD = EMERALD_GREEN;
    public static final Color WARNING_AMBER = new Color(245, 158, 11);  // #F59E0B Amber
    public static final Color DANGER_ROSE = new Color(239, 68, 68);     // #EF4444 Rose Red

    // Typography Colors
    public static final Color TEXT_PRIMARY = new Color(17, 24, 39);   // #111827
    public static final Color TEXT_SECONDARY = new Color(75, 85, 99);   // #4B5563
    public static final Color TEXT_MUTED = new Color(107, 114, 128);    // #6B7280
    public static final Color TEXT_WHITE = WHITE;

    // Fonts — Segoe UI throughout
    public static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 24);
    public static final Font FONT_SUBTITLE = new Font("Segoe UI", Font.BOLD, 17);
    public static final Font FONT_SECTION = new Font("Segoe UI", Font.BOLD, 14);
    public static final Font FONT_BODY = new Font("Segoe UI", Font.PLAIN, 14);
    public static final Font FONT_BODY_BOLD = new Font("Segoe UI", Font.BOLD, 14);
    public static final Font FONT_SMALL = new Font("Segoe UI", Font.PLAIN, 12);
    public static final Font FONT_SMALL_BOLD = new Font("Segoe UI", Font.BOLD, 12);
    public static final Font FONT_AMOUNT_LARGE = new Font("Segoe UI", Font.BOLD, 34);
    public static final Font FONT_AMOUNT_MEDIUM = new Font("Segoe UI", Font.BOLD, 22);

    // Rendering Helpers
    public static void applyAntiAliasing(Graphics g) {
        if (g instanceof Graphics2D) {
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        }
    }
}

