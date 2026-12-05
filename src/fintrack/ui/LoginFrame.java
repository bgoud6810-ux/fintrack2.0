package fintrack.ui;

import fintrack.dao.InMemoryDataStore;
import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcSecurityStateDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.model.User;
import fintrack.service.AuthService;
import fintrack.service.AuthService.LoginResult;
import fintrack.ui.components.RoundedButton;
import fintrack.ui.components.RoundedCard;
import fintrack.util.DatabaseConnection;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

/**
 * Premium FinTrack Login Screen.
 *
 * Split-screen design:
 *   <b>Left</b> — FinTrack branding, tagline "Pay Smart. Spend Wise.",
 *                and financial-themed visual elements on a navy canvas.
 *   <b>Right</b> — Clean white login card with rounded input fields,
 *                 password visibility toggle, and an emerald-green sign-in button.
 *
 * All existing login functionality, demo profile buttons, validation,
 * error messages, and session hand-off to MainFrame are preserved.
 */
public class LoginFrame extends JFrame {

    private final AuthService authService;
    private final boolean jdbcMode;

    private JTextField idField;
    private JPasswordField passwordField;
    private JLabel errorLabel;
    private RoundedButton loginButton;

    public LoginFrame() {
        super("FinTrack – Sign In");

        if (DatabaseConnection.isConfigured()) {
            this.jdbcMode = true;
            this.authService = new AuthService(new JdbcUserDao(), new JdbcAccountDao(), new JdbcSecurityStateDao());
        } else {
            this.jdbcMode = false;
            InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
            this.authService = new AuthService(dataStore.getUserDao(), dataStore.getAccountDao());
        }

        initUI();
    }

    private void initUI() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1000, 660);
        setResizable(false);
        setLocationRelativeTo(null);

        // Root split container: 1 column, 2 panels
        JPanel root = new JPanel(new GridLayout(1, 2, 0, 0));
        root.setBackground(UITheme.BG_MAIN);

        // ====================================================================
        // LEFT HERO PANEL — Branding & Visuals (Navy)
        // ====================================================================
        JPanel heroPanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                UITheme.applyAntiAliasing(g);
                Graphics2D g2 = (Graphics2D) g;

                // Solid navy background
                g2.setColor(UITheme.NAVY_PRIMARY);
                g2.fillRect(0, 0, getWidth(), getHeight());

                // Subtle decorative glows (financial / premium aesthetic)
                g2.setColor(new Color(8, 127, 91, 18));   // emerald glow
                g2.fillOval(getWidth() - 120, -60, 300, 300);

                g2.setColor(new Color(17, 24, 39, 40));    // deeper navy accent
                g2.fillOval(-80, getHeight() - 160, 260, 260);

                // Abstract finance motif: rising line chart (top-right)
                g2.setColor(new Color(255, 255, 255, 12));
                g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int[] xPts = {getWidth() - 260, getWidth() - 190, getWidth() - 130, getWidth() - 70};
                int[] yPts = {getHeight() - 120, getHeight() - 210, getHeight() - 160, getHeight() - 230};
                g2.drawPolyline(xPts, yPts, 4);
                g2.fillOval(xPts[0] - 4, yPts[0] - 4, 8, 8);
                g2.fillOval(xPts[1] - 4, yPts[1] - 4, 8, 8);
                g2.fillOval(xPts[2] - 4, yPts[2] - 4, 8, 8);
                g2.fillOval(xPts[3] - 4, yPts[3] - 4, 8, 8);

                // Bottom-left accent circle
                g2.setColor(new Color(8, 127, 91, 10));
                g2.fillOval(40, getHeight() - 140, 180, 180);
            }
        };
        heroPanel.setLayout(new BoxLayout(heroPanel, BoxLayout.Y_AXIS));
        heroPanel.setBorder(new EmptyBorder(56, 56, 56, 56));

        // Brand mark — FinTrack monogram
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
                "The next-generation Java fintech platform combining seamless digital " +
                "payments with deep spending awareness and multi-tier cryptographic " +
                "protection for your personal finances.</body></html>");
        descLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        heroPanel.add(brandMark);
        heroPanel.add(Box.createVerticalStrut(4));
        heroPanel.add(logoLabel);
        heroPanel.add(Box.createVerticalStrut(10));
        heroPanel.add(taglineLabel);
        heroPanel.add(Box.createVerticalStrut(22));
        heroPanel.add(descLabel);
        heroPanel.add(Box.createVerticalStrut(42));

        // Security feature badges
        heroPanel.add(createFeatureRow("🔐", "Section 15 — Password verification for every payment"));
        heroPanel.add(Box.createVerticalStrut(12));
        heroPanel.add(createFeatureRow("🛡️", "Brute-force lockout defense (3 failed attempts)"));
        heroPanel.add(Box.createVerticalStrut(12));
        heroPanel.add(createFeatureRow("⚠️", "Real-time spending limit & excess-expense alerts"));
        heroPanel.add(Box.createVerticalStrut(12));
        heroPanel.add(createFeatureRow("⛶", "Functional QR code generator & scanner"));

        heroPanel.add(Box.createVerticalGlue());

        // Footer note on hero
        JLabel heroFooter = new JLabel("© 2026 FinTrack — Premium Personal Finance");
        heroFooter.setFont(UITheme.FONT_SMALL);
        heroFooter.setForeground(new Color(107, 114, 128));
        heroFooter.setAlignmentX(Component.LEFT_ALIGNMENT);
        heroPanel.add(heroFooter);
        heroPanel.add(Box.createVerticalStrut(10));

        // ====================================================================
        // RIGHT LOGIN CARD — Clean white form
        // ====================================================================
        RoundedCard card = new RoundedCard(24, UITheme.CARD_BG);
        card.setLayout(new BorderLayout());
        card.setBorder(new EmptyBorder(0, 0, 0, 0));

        JPanel cardInner = new JPanel();
        cardInner.setLayout(new BoxLayout(cardInner, BoxLayout.Y_AXIS));
        cardInner.setBackground(UITheme.CARD_BG);
        cardInner.setBorder(new EmptyBorder(44, 48, 44, 48));

        // Header
        JLabel signinTitle = new JLabel("Welcome back");
        signinTitle.setFont(UITheme.FONT_TITLE);
        signinTitle.setForeground(UITheme.TEXT_PRIMARY);
        signinTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel signinSub = new JLabel("Enter your FinTrack credentials to access your wallet.");
        signinSub.setFont(UITheme.FONT_BODY);
        signinSub.setForeground(UITheme.TEXT_SECONDARY);
        signinSub.setAlignmentX(Component.LEFT_ALIGNMENT);

        // FinTrack ID / Mobile Field
        JLabel idHeader = new JLabel("FinTrack ID or Mobile Number");
        idHeader.setFont(UITheme.FONT_BODY_BOLD);
        idHeader.setForeground(UITheme.TEXT_PRIMARY);
        idHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        idField = new JTextField(jdbcMode ? "" : "alex@fintrack");
        idField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        idField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        idField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.CARD_BORDER, 1),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)
        ));
        idField.setBackground(UITheme.WHITE);
        idField.setForeground(UITheme.TEXT_PRIMARY);
        idField.setCaretColor(UITheme.EMERALD_GREEN);
        idField.setFocusTraversalKeysEnabled(true);

        // Focus highlight: emerald ring on focus
        idField.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                idField.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UITheme.EMERALD_GREEN, 2),
                        BorderFactory.createEmptyBorder(11, 15, 11, 15)
                ));
            }
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                idField.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UITheme.CARD_BORDER, 1),
                        BorderFactory.createEmptyBorder(12, 16, 12, 16)
                ));
            }
        });

        // Password Field
        JLabel pwdHeader = new JLabel("Account Password");
        pwdHeader.setFont(UITheme.FONT_BODY_BOLD);
        pwdHeader.setForeground(UITheme.TEXT_PRIMARY);
        pwdHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel pwdRow = new JPanel(new BorderLayout(8, 0));
        pwdRow.setBackground(UITheme.CARD_BG);
        pwdRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        pwdRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        passwordField = new JPasswordField(jdbcMode ? "" : "password123");
        passwordField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        passwordField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.CARD_BORDER, 1),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)
        ));
        passwordField.setBackground(UITheme.WHITE);
        passwordField.setForeground(UITheme.TEXT_PRIMARY);
        passwordField.setCaretColor(UITheme.EMERALD_GREEN);

        passwordField.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                passwordField.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UITheme.EMERALD_GREEN, 2),
                        BorderFactory.createEmptyBorder(11, 15, 11, 15)
                ));
            }
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                passwordField.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UITheme.CARD_BORDER, 1),
                        BorderFactory.createEmptyBorder(12, 16, 12, 16)
                ));
            }
        });

        JToggleButton showToggle = new JToggleButton("Show");
        showToggle.setFont(UITheme.FONT_SMALL_BOLD);
        showToggle.setForeground(UITheme.TEXT_MUTED);
        showToggle.setBackground(UITheme.WHITE);
        showToggle.setFocusPainted(false);
        showToggle.setBorderPainted(false);
        showToggle.setContentAreaFilled(false);
        showToggle.setCursor(new Cursor(Cursor.HAND_CURSOR));
        showToggle.addActionListener(e -> {
            if (showToggle.isSelected()) {
                passwordField.setEchoChar((char) 0);
                showToggle.setText("Hide");
                showToggle.setForeground(UITheme.EMERALD_GREEN);
            } else {
                passwordField.setEchoChar('•');
                showToggle.setText("Show");
                showToggle.setForeground(UITheme.TEXT_MUTED);
            }
        });

        pwdRow.add(passwordField, BorderLayout.CENTER);
        pwdRow.add(showToggle, BorderLayout.EAST);

        // Error message label
        errorLabel = new JLabel(" ");
        errorLabel.setFont(UITheme.FONT_SMALL);
        errorLabel.setForeground(UITheme.DANGER_ROSE);
        errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Sign In Button — Emerald Green
        loginButton = new RoundedButton("Sign In to FinTrack →",
                UITheme.EMERALD_GREEN, UITheme.ACCENT_EMERALD_HOVER, UITheme.WHITE);
        loginButton.setFont(new Font("Segoe UI", Font.BOLD, 15));
        loginButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
        loginButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginButton.addActionListener(e -> handleLogin());

        // Enter key listeners
        KeyAdapter enterListener = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    handleLogin();
                }
            }
        };
        idField.addKeyListener(enterListener);
        passwordField.addKeyListener(enterListener);

        // Quick-Select Demo Accounts Panel
        RoundedCard demoCard = new RoundedCard(16, new Color(247, 250, 252));
        demoCard.setLayout(new BoxLayout(demoCard, BoxLayout.Y_AXIS));
        demoCard.setBorder(new EmptyBorder(16, 18, 16, 18));
        demoCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));
        demoCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel demoTitle = new JLabel("⚡ One-click demo profiles");
        demoTitle.setFont(UITheme.FONT_SMALL_BOLD);
        demoTitle.setForeground(UITheme.TEXT_SECONDARY);
        demoTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel demoSub = new JLabel("(Password: password123)");
        demoSub.setFont(UITheme.FONT_SMALL);
        demoSub.setForeground(UITheme.TEXT_MUTED);
        demoSub.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel demoButtonsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        demoButtonsRow.setOpaque(false);
        demoButtonsRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton alexBtn = createDemoSelectBtn("Alex Morgan", "alex@fintrack");
        JButton priyaBtn = createDemoSelectBtn("Priya Sharma", "priya@fintrack");
        JButton rahulBtn = createDemoSelectBtn("Rahul Verma", "rahul@fintrack");

        demoButtonsRow.add(alexBtn);
        demoButtonsRow.add(priyaBtn);
        demoButtonsRow.add(rahulBtn);

        demoCard.add(demoTitle);
        demoCard.add(Box.createVerticalStrut(3));
        demoCard.add(demoSub);
        demoCard.add(Box.createVerticalStrut(10));
        demoCard.add(demoButtonsRow);

        // Assemble card
        cardInner.add(signinTitle);
        cardInner.add(Box.createVerticalStrut(4));
        cardInner.add(signinSub);
        cardInner.add(Box.createVerticalStrut(26));
        cardInner.add(idHeader);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(idField);
        cardInner.add(Box.createVerticalStrut(16));
        cardInner.add(pwdHeader);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(pwdRow);
        cardInner.add(Box.createVerticalStrut(8));
        cardInner.add(errorLabel);
        cardInner.add(Box.createVerticalStrut(16));
        cardInner.add(loginButton);
        cardInner.add(Box.createVerticalStrut(14));

        // Create Account / Sign Up link
        JPanel signUpLinkPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        signUpLinkPanel.setOpaque(false);
        signUpLinkPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel signUpPrompt = new JLabel("Don't have an account? ");
        signUpPrompt.setFont(UITheme.FONT_BODY);
        signUpPrompt.setForeground(UITheme.TEXT_SECONDARY);

        JButton signUpLink = new JButton("Create Account");
        signUpLink.setFont(UITheme.FONT_BODY_BOLD);
        signUpLink.setForeground(UITheme.EMERALD_GREEN);
        signUpLink.setBackground(UITheme.WHITE);
        signUpLink.setFocusPainted(false);
        signUpLink.setBorderPainted(false);
        signUpLink.setContentAreaFilled(false);
        signUpLink.setCursor(new Cursor(Cursor.HAND_CURSOR));
        signUpLink.setBorder(new EmptyBorder(0, 4, 0, 0));
        signUpLink.addActionListener(e -> {
            SignUpFrame signUpFrame = new SignUpFrame(LoginFrame.this);
            signUpFrame.setVisible(true);
            setVisible(false);
        });

        signUpLinkPanel.add(signUpPrompt);
        signUpLinkPanel.add(signUpLink);

        cardInner.add(signUpLinkPanel);
        cardInner.add(Box.createVerticalStrut(22));
        if (!jdbcMode) {
            cardInner.add(demoCard);
        } else {
            JLabel dbNotice = new JLabel("Connected to MySQL database (fintrack_new). Sign in with your registered email.");
            dbNotice.setFont(UITheme.FONT_SMALL);
            dbNotice.setForeground(UITheme.EMERALD_GREEN);
            dbNotice.setAlignmentX(Component.LEFT_ALIGNMENT);
            cardInner.add(dbNotice);
        }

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

    private JButton createDemoSelectBtn(String name, String id) {
        JButton btn = new JButton(name);
        btn.setFont(UITheme.FONT_SMALL_BOLD);
        btn.setForeground(UITheme.TEXT_PRIMARY);
        btn.setBackground(UITheme.WHITE);
        btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.CARD_BORDER, 1),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)
        ));
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btn.setFocusPainted(false);
        btn.setMargin(new Insets(0, 0, 0, 0));
        btn.addActionListener(e -> {
            idField.setText(id);
            passwordField.setText("password123");
            errorLabel.setText(" ");
        });
        return btn;
    }

    private void handleLogin() {
        String idOrMobile = idField.getText().trim();
        String password = new String(passwordField.getPassword());

        LoginResult result = authService.authenticate(idOrMobile, password);
        if (result.isSuccess()) {
            User user = result.getUser();
            // Launch MainFrame for the authenticated user
            SwingUtilities.invokeLater(() -> {
                MainFrame mainFrame = new MainFrame(this, authService, user);
                mainFrame.setVisible(true);
            });
            this.setVisible(false);
        } else {
            errorLabel.setText("<html><body style='width: 320px; color: #EF4444;'>" + result.getMessage() + "</body></html>");
            if (result.isLocked()) {
                loginButton.setEnabled(false);
                idField.setEnabled(false);
                passwordField.setEnabled(false);
            }
        }
    }

    public void onUserSignedOut() {
        passwordField.setText("");
        errorLabel.setText(" ");
        loginButton.setEnabled(true);
        idField.setEnabled(true);
        passwordField.setEnabled(true);
        this.setVisible(true);
        this.setLocationRelativeTo(null);
    }
}
