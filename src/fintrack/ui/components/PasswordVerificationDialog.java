package fintrack.ui.components;

import fintrack.model.SecurityToken;
import fintrack.service.SecurityService;
import fintrack.service.SecurityService.VerificationResult;
import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

/**
 * Section 15 Reusable Security Modal Dialog.
 * Enforces cryptographic password verification before proceeding with any sensitive action.
 */
public class PasswordVerificationDialog extends JDialog {

    private final SecurityService securityService;
    private final String userId;
    private final String operationType;
    private final String operationDescription;

    private JPasswordField passwordField;
    private JLabel errorLabel;
    private RoundedButton verifyButton;
    private SecurityToken acquiredToken = null;

    public PasswordVerificationDialog(Window parent, SecurityService securityService, String userId,
                                      String operationType, String operationDescription) {
        super(parent, "Security Verification", ModalityType.APPLICATION_MODAL);
        this.securityService = securityService;
        this.userId = userId;
        this.operationType = operationType;
        this.operationDescription = operationDescription;

        initUI();
    }

    private void initUI() {
        setSize(420, 320);
        setResizable(false);
        setLocationRelativeTo(getParent());
        getContentPane().setBackground(UITheme.CARD_BG);
        setLayout(new BorderLayout());

        JPanel container = new JPanel();
        container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));
        container.setBackground(UITheme.CARD_BG);
        container.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));

        // Shield Icon & Title
        JLabel titleLabel = new JLabel("Security Verification");
        titleLabel.setFont(UITheme.FONT_TITLE);
        titleLabel.setForeground(UITheme.TEXT_PRIMARY);
        titleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel descLabel = new JLabel("<html><body style='width: 320px;'>" + operationDescription + "</body></html>");
        descLabel.setFont(UITheme.FONT_BODY);
        descLabel.setForeground(UITheme.TEXT_SECONDARY);
        descLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Password input container
        JLabel pwdHeader = new JLabel("Enter Account Password");
        pwdHeader.setFont(UITheme.FONT_BODY_BOLD);
        pwdHeader.setForeground(UITheme.TEXT_PRIMARY);
        pwdHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel pwdInputPanel = new JPanel(new BorderLayout(8, 0));
        pwdInputPanel.setBackground(UITheme.CARD_BG);
        pwdInputPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        pwdInputPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        passwordField = new JPasswordField();
        passwordField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        passwordField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.CARD_BORDER, 1),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));

        // Toggle visibility button
        JToggleButton toggleBtn = new JToggleButton("Show");
        toggleBtn.setFont(UITheme.FONT_SMALL_BOLD);
        toggleBtn.setFocusPainted(false);
        toggleBtn.addActionListener(e -> {
            if (toggleBtn.isSelected()) {
                passwordField.setEchoChar((char) 0);
                toggleBtn.setText("Hide");
            } else {
                passwordField.setEchoChar('•');
                toggleBtn.setText("Show");
            }
        });

        pwdInputPanel.add(passwordField, BorderLayout.CENTER);
        pwdInputPanel.add(toggleBtn, BorderLayout.EAST);

        // Error message label
        errorLabel = new JLabel(" ");
        errorLabel.setFont(UITheme.FONT_SMALL);
        errorLabel.setForeground(UITheme.DANGER_ROSE);
        errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Action Buttons
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttonPanel.setBackground(UITheme.CARD_BG);
        buttonPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        RoundedButton cancelBtn = RoundedButton.createSecondary("Cancel");
        cancelBtn.setPreferredSize(new Dimension(90, 38));
        cancelBtn.addActionListener(e -> {
            acquiredToken = null;
            dispose();
        });

        verifyButton = RoundedButton.createPrimary("Authorize");
        verifyButton.setPreferredSize(new Dimension(110, 38));
        verifyButton.addActionListener(e -> handleVerification());

        passwordField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    handleVerification();
                }
            }
        });

        buttonPanel.add(cancelBtn);
        buttonPanel.add(verifyButton);

        // Assemble
        container.add(titleLabel);
        container.add(Box.createVerticalStrut(6));
        container.add(descLabel);
        container.add(Box.createVerticalStrut(18));
        container.add(pwdHeader);
        container.add(Box.createVerticalStrut(8));
        container.add(pwdInputPanel);
        container.add(Box.createVerticalStrut(6));
        container.add(errorLabel);
        container.add(Box.createVerticalStrut(16));
        container.add(buttonPanel);

        add(container, BorderLayout.CENTER);
    }

    private void handleVerification() {
        String pwd = new String(passwordField.getPassword());
        if (pwd.trim().isEmpty()) {
            errorLabel.setText("Password cannot be blank.");
            return;
        }

        VerificationResult result = securityService.verifyPassword(userId, pwd, operationType);
        if (result.isSuccess()) {
            this.acquiredToken = result.getToken();
            dispose();
        } else {
            errorLabel.setText("<html><body style='width: 320px; color: #EF4444;'>" + result.getMessage() + "</body></html>");
            passwordField.setText("");
            if (result.isLocked()) {
                passwordField.setEnabled(false);
                verifyButton.setEnabled(false);
            }
        }
    }

    public SecurityToken getAcquiredToken() {
        return acquiredToken;
    }

    /**
     * Static helper method to prompt for verification and return the single-use token.
     */
    public static SecurityToken prompt(Window parent, SecurityService securityService, String userId,
                                       String operationType, String description) {
        PasswordVerificationDialog dialog = new PasswordVerificationDialog(parent, securityService, userId, operationType, description);
        dialog.setVisible(true); // blocks until disposed
        return dialog.getAcquiredToken();
    }
}

