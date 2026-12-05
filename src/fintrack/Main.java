package fintrack;

import fintrack.ui.LoginFrame;

import javax.swing.*;

/**
 * FinTrack Application Entry Point.
 * Launches the modern Java Swing fintech application starting with the secure login screen.
 */
public class Main {
    public static void main(String[] args) {
        // Set system look and feel for native font rendering
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        // Enable system anti-aliasing hints
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");

        SwingUtilities.invokeLater(() -> {
            LoginFrame loginFrame = new LoginFrame();
            loginFrame.setVisible(true);
        });
    }
}
