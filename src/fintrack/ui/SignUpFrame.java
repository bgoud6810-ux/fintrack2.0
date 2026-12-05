package fintrack.ui;

import fintrack.dao.InMemoryDataStore;
import fintrack.service.RegistrationService;
import fintrack.util.DatabaseConnection;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

import fintrack.ui.components.RoundedCard;

/**
 * Premium FinTrack Sign-Up / Registration Screen.
 *
 * Mirrors the LoginFrame split-screen aesthetic:
 *   <b>Left</b> — FinTrack branding on a navy canvas.
 *   <b>Right</b> — Clean white registration card with rounded input fields,
 *                  password show/hide toggles, password-strength guidance,
 *                  and an emerald-green Create Account button.
 *
 * Registration is handled by {@link RegistrationService}, which performs
 * validation, duplicate-email detection, PBKDF2 password hashing, and atomic
 * user + account creation inside a single database transaction.
 */
public class SignUpFrame extends JFrame {

    private final LoginFrame loginFrame;

    private JTextField nameField;
    private JTextField emailField;
    private JTextField phoneField;
    private JPasswordField passwordField;
    private JPasswordField confirmPasswordField;
    private JLabel strengthLabel;
    private JLabel errorLabel;
    private JLabel successLabel;
    private JButton createAccountButton;

    public SignUpFrame(LoginFrame loginFrame) {
        super("FinTrack – Create Account");
        this.loginFrame = loginFrame;
        initUI();
    }

    private void initUI() {
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1000, 700);
        setResizable(false);
        setLocationRelativeTo(null);

        // Root split container
        JPanel root = new JPanel(new GridLayout(1, 2, 0, 0));
        root.setBackground(UITheme.BG_MAIN);

        // ====================================================================
        // LEFT HERO PANEL — Branding (Navy)
        // ====================================================================
        JPanel heroPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                UITheme.applyAntiAliasing(g);
                Graphics2D g2 = (Graphics2D) g;

                g2.setColor(UITheme.NAVY_PRIMARY);
                g2.fillRect(0, 0, getWidth(), getHeight());

                // Subtle decorative glows
                g2.setColor(new Color(8, 127, 91, 18));
                g2.fillOval(getWidth() - 120, -60, 300, 300);

                g2.setColor(new Color(17, 24, 39, 40));
                g2.fillOval(-80, getHeight() - 160, 260, 260);

                // Abstract finance motif: rising line chart
                g2.setColor(new Color(255, 255, 255, 12));
                g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int[] xPts = {getWidth() - 260, getWidth() - 190, getWidth() - 130, getWidth() - 70};
                int[] yPts = {getHeight() - 120, getHeight() - 210, getHeight() - 160, getHeight() - 230};
                g2.drawPolyline(xPts, yPts, 4);
                g2.fillOval(xPts[0] - 4, yPts[0] - 4, 8, 8);
                g2.fillOval(xPts[1] - 4, yPts[1] - 4, 8, 8);
                g2.fillOval(xPts[2] - 4, yPts[2] - 4, 8, 8);
                g2.fillOval(xPts[3] - 4, yPts[3] - 4, 8, 8);

                g2.setColor(new Color(8, 127, 91, 10));
                g2.fillOval(40, getHeight() - 140, 180, 180);
            }
        };
        heroPanel.setLayout(new BoxLayout(heroPanel, BoxLayout.Y_AXIS));
        heroPanel.setBorder(new EmptyBorder(56, 56, 56, 56));

        JLabel brandMark = new JLabel("FT");
        brandMark.setFont(new Font("Segoe UI", Font.BOLD, 44));
        brandMark.setForeground(UITheme.EMERALD_GREEN);
        brandMark.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel logoLabel = new JLabel("FinTrack");
        logoLabel.setFont(new Font("Segoe UI", Font.BOLD, 40));
        logoLabel.setForeground(UITheme.WHITE);
        logoLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel taglineLabel = new JLabel("Pay Smart. Spend Wise.");
        taglineLabel.setFont(UITheme.FONT_SUBTITLE);
        taglineLabel.setForeground(new Color(203, 213, 225));
        taglineLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel descLabel = new JLabel(
                "<html><body style='width: 340px; color: #9CA3AF; font-size: 13.5px; line-height: 1.6;'>" +
                "Join FinTrack and take control of your personal finances. Secure digital " +
                "payments, real-time spending alerts, and category budgets — all protected " +
                "by PBKDF2 password hashing and brute-force lockout defense.</body></html>");
        descLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        heroPanel.add(brandMark);
        heroPanel.add(Box.createVerticalStrut(4));
        heroPanel.add(logoLabel);
        heroPanel.add(Box.createVerticalStrut(10));
        heroPanel.add(taglineLabel);
        heroPanel.add(Box.createVerticalStrut(22));
        heroPanel.add(descLabel);
        heroPanel.add(Box.createVerticalStrut(42));

        heroPanel.add(createFeatureRow("🔐", "PBKDF2 password hashing (600K iterations)"));
        heroPanel.add(Box.createVerticalStrut(12));
        heroPanel.add(createFeatureRow("🛡️", "Brute-force lockout defense"));
        heroPanel.add(Box.createVerticalStrut(12));
        heroPanel.add(createFeatureRow("⚠️", "Real-time spending limit alerts"));
        heroPanel.add(Box.createVerticalStrut(12));
        heroPanel.add(createFeatureRow("💳", "Free wallet account with every registration"));

        heroPanel.add(Box.createVerticalGlue());

        JLabel heroFooter = new JLabel("© 2026 FinTrack — Premium Personal Finance");
        heroFooter.setFont(UITheme.FONT_SMALL);
        heroFooter.setForeground(new Color(107, 114, 128));
        heroFooter.setAlignmentX(Component.LEFT_ALIGNMENT);
        heroPanel.add(heroFooter);
        heroPanel.add(Box.createVerticalStrut(10));

        // ====================================================================
        // RIGHT REGISTRATION CARD — Clean white form
        // ====================================================================
        RoundedCard card = new RoundedCard(24, UITheme.CARD_BG);
        card.setLayout(new BorderLayout());

        JPanel cardInner = new JPanel();
        cardInner.setLayout(new BoxLayout(cardInner, BoxLayout.Y_AXIS));
        cardInner.setBackground(UITheme.CARD_BG);
        cardInner.setBorder(new EmptyBorder(44, 48, 44, 48));

        // Header
        JLabel createTitle = new JLabel("Create Account");
        createTitle.setFont(UITheme.FONT_TITLE);
        createTitle.setForeground(UITheme.TEXT_PRIMARY);
        createTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel createSub = new JLabel("Join FinTrack and start managing your money securely.");
        createSub.setFont(UITheme.FONT_BODY);
        createSub.setForeground(UITheme.TEXT_SECONDARY);
        createSub.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Full Name
        JLabel nameHeader = new JLabel("Full Name");
        nameHeader.setFont(UITheme.FONT_BODY_BOLD);
        nameHeader.setForeground(UITheme.TEXT_PRIMARY);
        nameHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        nameField = new JTextField();
        nameField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        nameField.setBorder(createFieldBorder());
        nameField.setBackground(UITheme.WHITE);
        nameField.setForeground(UITheme.TEXT_PRIMARY);
        nameField.setCaretColor(UITheme.EMERALD_GREEN);
        addFocusBorder(nameField);

        // Email
        JLabel emailHeader = new JLabel("Email Address");
        emailHeader.setFont(UITheme.FONT_BODY_BOLD);
        emailHeader.setForeground(UITheme.TEXT_PRIMARY);
        emailHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        emailField = new JTextField();
        emailField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        emailField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        emailField.setBorder(createFieldBorder());
        emailField.setBackground(UITheme.WHITE);
        emailField.setForeground(UITheme.TEXT_PRIMARY);
        emailField.setCaretColor(UITheme.EMERALD_GREEN);
        addFocusBorder(emailField);

        // Phone
        JLabel phoneHeader = new JLabel("Phone Number (optional)");
        phoneHeader.setFont(UITheme.FONT_BODY_BOLD);
        phoneHeader.setForeground(UITheme.TEXT_PRIMARY);
        phoneHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        phoneField = new JTextField();
        phoneField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        phoneField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        phoneField.setBorder(createFieldBorder());
        phoneField.setBackground(UITheme.WHITE);
        phoneField.setForeground(UITheme.TEXT_PRIMARY);
        phoneField.setCaretColor(UITheme.EMERALD_GREEN);
        addFocusBorder(phoneField);

        // Password
        JLabel pwdHeader = new JLabel("Password");
        pwdHeader.setFont(UITheme.FONT_BODY_BOLD);
        pwdHeader.setForeground(UITheme.TEXT_PRIMARY);
        pwdHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel pwdRow = new JPanel(new BorderLayout(8, 0));
        pwdRow.setBackground(UITheme.CARD_BG);
        pwdRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        pwdRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        passwordField = new JPasswordField();
        passwordField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        passwordField.setBorder(createFieldBorder());
        passwordField.setBackground(UITheme.WHITE);
        passwordField.setForeground(UITheme.TEXT_PRIMARY);
        passwordField.setCaretColor(UITheme.EMERALD_GREEN);
        addFocusBorder(passwordField);

        JToggleButton pwdShowToggle = new JToggleButton("Show");
        pwdShowToggle.setFont(UITheme.FONT_SMALL_BOLD);
        pwdShowToggle.setForeground(UITheme.TEXT_MUTED);
        pwdShowToggle.setBackground(UITheme.WHITE);
        pwdShowToggle.setFocusPainted(false);
        pwdShowToggle.setBorderPainted(false);
        pwdShowToggle.setContentAreaFilled(false);
        pwdShowToggle.setCursor(new Cursor(Cursor.HAND_CURSOR));
        pwdShowToggle.addActionListener(e -> {
            if (pwdShowToggle.isSelected()) {
                passwordField.setEchoChar((char) 0);
                pwdShowToggle.setText("Hide");
                pwdShowToggle.setForeground(UITheme.EMERALD_GREEN);
            } else {
                passwordField.setEchoChar('•');
                pwdShowToggle.setText("Show");
                pwdShowToggle.setForeground(UITheme.TEXT_MUTED);
            }
        });

        pwdRow.add(passwordField, BorderLayout.CENTER);
        pwdRow.add(pwdShowToggle, BorderLayout.EAST);

        // Confirm Password
        JLabel confirmPwdHeader = new JLabel("Confirm Password");
        confirmPwdHeader.setFont(UITheme.FONT_BODY_BOLD);
        confirmPwdHeader.setForeground(UITheme.TEXT_PRIMARY);
        confirmPwdHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel confirmPwdRow = new JPanel(new BorderLayout(8, 0));
        confirmPwdRow.setBackground(UITheme.CARD_BG);
        confirmPwdRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        confirmPwdRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        confirmPasswordField = new JPasswordField();
        confirmPasswordField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        confirmPasswordField.setBorder(createFieldBorder());
        confirmPasswordField.setBackground(UITheme.WHITE);
        confirmPasswordField.setForeground(UITheme.TEXT_PRIMARY);
        confirmPasswordField.setCaretColor(UITheme.EMERALD_GREEN);
        addFocusBorder(confirmPasswordField);

        JToggleButton confirmShowToggle = new JToggleButton("Show");
        confirmShowToggle.setFont(UITheme.FONT_SMALL_BOLD);
        confirmShowToggle.setForeground(UITheme.TEXT_MUTED);
        confirmShowToggle.setBackground(UITheme.WHITE);
        confirmShowToggle.setFocusPainted(false);
        confirmShowToggle.setBorderPainted(false);
        confirmShowToggle.setContentAreaFilled(false);
        confirmShowToggle.setCursor(new Cursor(Cursor.HAND_CURSOR));
        confirmShowToggle.addActionListener(e -> {
            if (confirmShowToggle.isSelected()) {
                confirmPasswordField.setEchoChar((char) 0);
                confirmShowToggle.setText("Hide");
                confirmShowToggle.setForeground(UITheme.EMERALD_GREEN);
            } else {
                confirmPasswordField.setEchoChar('•');
                confirmShowToggle.setText("Show");
                confirmShowToggle.setForeground(UITheme.TEXT_MUTED);
            }
        });

        confirmPwdRow.add(confirmPasswordField, BorderLayout.CENTER);
        confirmPwdRow.add(confirmShowToggle, BorderLayout.EAST);

        // Password strength label
        strengthLabel = new JLabel("Password strength: —");
        strengthLabel.setFont(UITheme.FONT_SMALL);
        strengthLabel.setForeground(UITheme.TEXT_MUTED);
        strengthLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Password strength update listener
        KeyAdapter strengthListener = new KeyAdapter() {
            @Override
            public void keyReleased(KeyEvent e) {
                updatePasswordStrength();
            }
        };
        passwordField.addKeyListener(strengthListener);
        confirmPasswordField.addKeyListener(strengthListener);

        // Error message label
        errorLabel = new JLabel(" ");
        errorLabel.setFont(UITheme.FONT_SMALL);
        errorLabel.setForeground(UITheme.DANGER_ROSE);
        errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Success message label
        successLabel = new JLabel(" ");
        successLabel.setFont(UITheme.FONT_SMALL_BOLD);
        successLabel.setForeground(UITheme.EMERALD_GREEN);
        successLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Create Account button — Emerald Green
        createAccountButton = new JButton("Create Account");
        createAccountButton.setFont(new Font("Segoe UI", Font.BOLD, 15));
        createAccountButton.setForeground(UITheme.WHITE);
        createAccountButton.setBackground(UITheme.EMERALD_GREEN);
        createAccountButton.setFocusPainted(false);
        createAccountButton.setBorderPainted(false);
        createAccountButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        createAccountButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
        createAccountButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        createAccountButton.addActionListener(e -> handleRegister());

        // Hover effect for Create Account button
        createAccountButton.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                if (createAccountButton.isEnabled()) {
                    createAccountButton.setBackground(UITheme.ACCENT_EMERALD_HOVER);
                }
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                createAccountButton.setBackground(UITheme.EMERALD_GREEN);
            }
        });

        // Enter key listeners
        KeyAdapter enterListener = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    handleRegister();
                }
            }
        };
        nameField.addKeyListener(enterListener);
        emailField.addKeyListener(enterListener);
        phoneField.addKeyListener(enterListener);
        passwordField.addKeyListener(enterListener);
        confirmPasswordField.addKeyListener(enterListener);

        // Sign In link
        JPanel signInLinkPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        signInLinkPanel.setOpaque(false);
        signInLinkPanel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel signInPrompt = new JLabel("Already have an account? ");
        signInPrompt.setFont(UITheme.FONT_BODY);
        signInPrompt.setForeground(UITheme.TEXT_SECONDARY);

        JButton signInLink = new JButton("Sign In");
        signInLink.setFont(UITheme.FONT_BODY_BOLD);
        signInLink.setForeground(UITheme.EMERALD_GREEN);
        signInLink.setBackground(UITheme.WHITE);
        signInLink.setFocusPainted(false);
        signInLink.setBorderPainted(false);
        signInLink.setContentAreaFilled(false);
        signInLink.setCursor(new Cursor(Cursor.HAND_CURSOR));
        signInLink.setBorder(new EmptyBorder(0, 4, 0, 0));
        signInLink.addActionListener(e -> {
            if (loginFrame != null) {
                loginFrame.setVisible(true);
                loginFrame.onUserSignedOut();
            }
            dispose();
        });

        signInLinkPanel.add(signInPrompt);
        signInLinkPanel.add(signInLink);

        // Assemble card
        cardInner.add(createTitle);
        cardInner.add(Box.createVerticalStrut(4));
        cardInner.add(createSub);
        cardInner.add(Box.createVerticalStrut(26));
        cardInner.add(nameHeader);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(nameField);
        cardInner.add(Box.createVerticalStrut(14));
        cardInner.add(emailHeader);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(emailField);
        cardInner.add(Box.createVerticalStrut(14));
        cardInner.add(phoneHeader);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(phoneField);
        cardInner.add(Box.createVerticalStrut(14));
        cardInner.add(pwdHeader);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(pwdRow);
        cardInner.add(Box.createVerticalStrut(14));
        cardInner.add(confirmPwdHeader);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(confirmPwdRow);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(strengthLabel);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(errorLabel);
        cardInner.add(Box.createVerticalStrut(4));
        cardInner.add(successLabel);
        cardInner.add(Box.createVerticalStrut(16));
        cardInner.add(createAccountButton);
        cardInner.add(Box.createVerticalStrut(22));
        cardInner.add(signInLinkPanel);

        card.add(cardInner, BorderLayout.CENTER);

        // Wrap card in a panel so it is vertically centered within the right half
        JPanel cardWrapper = new JPanel(new GridBagLayout());
        cardWrapper.setBackground(UITheme.BG_MAIN);
        cardWrapper.add(card);

        root.add(heroPanel);
        root.add(cardWrapper);

        setContentPane(root);
    }

    private JPanel createFeatureRow(String icon, String text) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel iconLbl = new JLabel(icon);
        iconLbl.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 15));

        JLabel textLbl = new JLabel(text);
        textLbl.setFont(UITheme.FONT_BODY);
        textLbl.setForeground(new Color(203, 213, 225));

        row.add(iconLbl);
        row.add(textLbl);
        return row;
    }

    private Border createFieldBorder() {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.CARD_BORDER, 1),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)
        );
    }

    private void addFocusBorder(JTextField field) {
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                field.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UITheme.EMERALD_GREEN, 2),
                        BorderFactory.createEmptyBorder(11, 15, 11, 15)
                ));
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                field.setBorder(createFieldBorder());
            }
        });
    }

    private void addFocusBorder(JPasswordField field) {
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                field.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UITheme.EMERALD_GREEN, 2),
                        BorderFactory.createEmptyBorder(11, 15, 11, 15)
                ));
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                field.setBorder(createFieldBorder());
            }
        });
    }

    private void updatePasswordStrength() {
        String password = new String(passwordField.getPassword());
        String strength = RegistrationService.assessPasswordStrength(password);
        strengthLabel.setText("Password strength: " + strength);
        switch (strength) {
            case "Weak":
                strengthLabel.setForeground(UITheme.DANGER_ROSE);
                break;
            case "Medium":
                strengthLabel.setForeground(UITheme.WARNING_AMBER);
                break;
            case "Strong":
                strengthLabel.setForeground(UITheme.EMERALD_GREEN);
                break;
            default:
                strengthLabel.setForeground(UITheme.TEXT_MUTED);
        }
    }

    private void clearMessages() {
        errorLabel.setText(" ");
        successLabel.setText(" ");
    }

    private void handleRegister() {
        clearMessages();

        String fullName = nameField.getText().trim();
        String email = emailField.getText().trim();
        String phone = phoneField.getText().trim();
        String password = new String(passwordField.getPassword());
        String confirmPassword = new String(confirmPasswordField.getPassword());

        // Client-side validation
        if (password.isEmpty() || confirmPassword.isEmpty()) {
            errorLabel.setText("Please enter and confirm your password.");
            return;
        }
        if (!password.equals(confirmPassword)) {
            errorLabel.setText("Passwords do not match. Please try again.");
            return;
        }

        // Use the same data source as the desktop login screen. When MySQL
        // credentials are configured, registration persists to MySQL (the web
        // application can sign in immediately). Without credentials, the
        // desktop demo stays self-consistent by registering in memory.
        RegistrationService service;
        if (DatabaseConnection.isConfigured()) {
            service = new RegistrationService();
        } else {
            InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
            service = new RegistrationService(dataStore.getUserDao(), dataStore.getAccountDao());
        }
        RegistrationService.Result result = service.register(fullName, email, phone, password);

        if (result.success) {
            successLabel.setText(result.message);
            errorLabel.setText(" ");
            // Disable form to prevent duplicate submission
            setFormEnabled(false);
            // Auto-return to login after a short delay
            Timer timer = new Timer(2000, e -> {
                if (loginFrame != null) {
                    loginFrame.setVisible(true);
                    loginFrame.onUserSignedOut();
                }
                dispose();
            });
            timer.setRepeats(false);
            timer.start();
        } else {
            errorLabel.setText("<html><body style='width: 340px; color: #EF4444;'>" + result.message + "</body></html>");
            successLabel.setText(" ");
        }
    }

    private void setFormEnabled(boolean enabled) {
        nameField.setEnabled(enabled);
        emailField.setEnabled(enabled);
        phoneField.setEnabled(enabled);
        passwordField.setEnabled(enabled);
        confirmPasswordField.setEnabled(enabled);
        createAccountButton.setEnabled(enabled);
    }
}
