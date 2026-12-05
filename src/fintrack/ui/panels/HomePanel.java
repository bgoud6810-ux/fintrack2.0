package fintrack.ui.panels;

import fintrack.dao.ChatDao;
import fintrack.dao.ContactDao;
import fintrack.model.*;
import fintrack.service.*;
import fintrack.ui.MainFrame;
import fintrack.ui.UITheme;
import fintrack.ui.components.*;
import fintrack.util.QRCodeUtil;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * HOME SECTION: Central payment, account balance, QR scanner, and communication dashboard.
 * Enforces password verification for every payment and real-time spending limit warnings.
 */
public class HomePanel extends JPanel {

    private final MainFrame mainFrame;
    private final AuthService authService;
    private final AccountService accountService;
    private final TransactionService transactionService;
    private final SecurityService securityService;
    private final SpendingAlertService spendingAlertService;
    private final ContactDao contactDao;
    private final ChatDao chatDao;

    // UI Elements that refresh
    private JLabel balanceValueLabel;
    private JButton eyeToggleBtn;
    private boolean isBalanceMasked = true;
    private JPanel recentTxListPanel;
    private JLabel incomeValueLabel;
    private JLabel expenseValueLabel;

    public HomePanel(MainFrame mainFrame, AuthService authService, AccountService accountService,
                     TransactionService transactionService, SecurityService securityService,
                     SpendingAlertService spendingAlertService, ContactDao contactDao, ChatDao chatDao) {
        this.mainFrame = mainFrame;
        this.authService = authService;
        this.accountService = accountService;
        this.transactionService = transactionService;
        this.securityService = securityService;
        this.spendingAlertService = spendingAlertService;
        this.contactDao = contactDao;
        this.chatDao = chatDao;

        initUI();
    }

    private void initUI() {
        setLayout(new BorderLayout());
        setBackground(UITheme.BG_MAIN);

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(UITheme.BG_MAIN);
        content.setBorder(new EmptyBorder(24, 28, 24, 28));

        // 1. Header with greeting and tagline
        User current = authService.getCurrentUser();
        String name = current != null ? current.getFullName() : "User";

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(UITheme.BG_MAIN);
        headerPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));

        JLabel welcomeLabel = new JLabel("Welcome back, " + name);
        welcomeLabel.setFont(UITheme.FONT_TITLE);
        welcomeLabel.setForeground(UITheme.TEXT_PRIMARY);

        JLabel taglineLabel = new JLabel("Pay Smart. Spend Wise. Stay Secure.");
        taglineLabel.setFont(UITheme.FONT_BODY);
        taglineLabel.setForeground(UITheme.TEXT_SECONDARY);

        headerPanel.add(welcomeLabel, BorderLayout.NORTH);
        headerPanel.add(taglineLabel, BorderLayout.SOUTH);

        // 2. Account Balance Gradient Card + Action Buttons Row
        JPanel topGrid = new JPanel(new GridLayout(1, 2, 20, 0));
        topGrid.setBackground(UITheme.BG_MAIN);
        topGrid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 175));

        // Balance Card
        GradientCard balanceCard = new GradientCard(UITheme.PRIMARY_BLUE, UITheme.ACCENT_PURPLE, 18);
        balanceCard.setLayout(new BorderLayout());
        balanceCard.setBorder(new EmptyBorder(18, 22, 18, 22));

        JPanel balTop = new JPanel(new BorderLayout());
        balTop.setOpaque(false);
        JLabel balTitle = new JLabel("Total Wallet Balance");
        balTitle.setFont(UITheme.FONT_SMALL_BOLD);
        balTitle.setForeground(new Color(224, 231, 255));

        eyeToggleBtn = new JButton("👁 Show");
        eyeToggleBtn.setFont(UITheme.FONT_SMALL_BOLD);
        eyeToggleBtn.setForeground(Color.WHITE);
        eyeToggleBtn.setBackground(new Color(255, 255, 255, 45));
        eyeToggleBtn.setOpaque(true);
        eyeToggleBtn.setFocusPainted(false);
        eyeToggleBtn.setBorder(new EmptyBorder(4, 10, 4, 10));
        eyeToggleBtn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        eyeToggleBtn.addActionListener(e -> toggleBalanceVisibility());

        balTop.add(balTitle, BorderLayout.WEST);
        balTop.add(eyeToggleBtn, BorderLayout.EAST);

        balanceValueLabel = new JLabel("₹ ••••••••");
        balanceValueLabel.setFont(UITheme.FONT_AMOUNT_LARGE);
        balanceValueLabel.setForeground(Color.WHITE);

        JPanel balBottom = new JPanel(new BorderLayout());
        balBottom.setOpaque(false);
        JLabel accNoLabel = new JLabel("FinTrack ID: " + (current != null ? current.getPaymentId() : ""));
        accNoLabel.setFont(UITheme.FONT_SMALL);
        accNoLabel.setForeground(new Color(224, 231, 255));

        RoundedButton depositBtn = new RoundedButton("+ Top Up", new Color(255, 255, 255, 60), new Color(255, 255, 255, 90), Color.WHITE);
        depositBtn.setPreferredSize(new Dimension(90, 30));
        depositBtn.setCornerRadius(8);
        depositBtn.addActionListener(e -> openDepositDialog());

        balBottom.add(accNoLabel, BorderLayout.WEST);
        balBottom.add(depositBtn, BorderLayout.EAST);

        balanceCard.add(balTop, BorderLayout.NORTH);
        balanceCard.add(balanceValueLabel, BorderLayout.CENTER);
        balanceCard.add(balBottom, BorderLayout.SOUTH);

        // Quick Actions Grid (Send, Scan & Pay, My QR, Chat/Requests)
        RoundedCard actionsCard = new RoundedCard(18, UITheme.CARD_BG);
        actionsCard.setLayout(new GridLayout(2, 2, 12, 12));
        actionsCard.setBorder(new EmptyBorder(16, 16, 16, 16));

        RoundedButton sendBtn = new RoundedButton("✈ Send Money", UITheme.PRIMARY_BLUE, UITheme.PRIMARY_HOVER, Color.WHITE);
        sendBtn.addActionListener(e -> openSendMoneyDialog());

        RoundedButton scanBtn = new RoundedButton("⛶ Scan & Pay", UITheme.ACCENT_PURPLE, new Color(109, 40, 217), Color.WHITE);
        scanBtn.addActionListener(e -> openQRScannerDialog());

        RoundedButton myQrBtn = new RoundedButton("❖ Receive / My QR", UITheme.ACCENT_TEAL, new Color(15, 118, 110), Color.WHITE);
        myQrBtn.addActionListener(e -> openPersonalQRDialog());

        RoundedButton chatBtn = new RoundedButton("💬 Contacts & Chat", UITheme.BG_DARK, new Color(30, 41, 59), Color.WHITE);
        chatBtn.addActionListener(e -> openContactsChatDialog());

        actionsCard.add(sendBtn);
        actionsCard.add(scanBtn);
        actionsCard.add(myQrBtn);
        actionsCard.add(chatBtn);

        topGrid.add(balanceCard);
        topGrid.add(actionsCard);

        // 3. Month Flow Indicators (Inflow vs Outflow)
        JPanel flowGrid = new JPanel(new GridLayout(1, 2, 20, 0));
        flowGrid.setBackground(UITheme.BG_MAIN);
        flowGrid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 75));

        RoundedCard inflowCard = new RoundedCard(14, UITheme.CARD_BG);
        inflowCard.setLayout(new BorderLayout());
        inflowCard.setBorder(new EmptyBorder(12, 18, 12, 18));
        JLabel inLabel = new JLabel("Total Inflow (Deposits & Received)");
        inLabel.setFont(UITheme.FONT_SMALL);
        inLabel.setForeground(UITheme.TEXT_SECONDARY);
        incomeValueLabel = new JLabel("₹ 0.00");
        incomeValueLabel.setFont(UITheme.FONT_AMOUNT_MEDIUM);
        incomeValueLabel.setForeground(UITheme.SUCCESS_EMERALD);
        inflowCard.add(inLabel, BorderLayout.NORTH);
        inflowCard.add(incomeValueLabel, BorderLayout.CENTER);

        RoundedCard outflowCard = new RoundedCard(14, UITheme.CARD_BG);
        outflowCard.setLayout(new BorderLayout());
        outflowCard.setBorder(new EmptyBorder(12, 18, 12, 18));
        JLabel outLabel = new JLabel("Total Outflow (Expenses & Transfers)");
        outLabel.setFont(UITheme.FONT_SMALL);
        outLabel.setForeground(UITheme.TEXT_SECONDARY);
        expenseValueLabel = new JLabel("₹ 0.00");
        expenseValueLabel.setFont(UITheme.FONT_AMOUNT_MEDIUM);
        expenseValueLabel.setForeground(UITheme.DANGER_ROSE);
        outflowCard.add(outLabel, BorderLayout.NORTH);
        outflowCard.add(expenseValueLabel, BorderLayout.CENTER);

        flowGrid.add(inflowCard);
        flowGrid.add(outflowCard);

        // 4. Recent Activity Section
        JPanel recentHeader = new JPanel(new BorderLayout());
        recentHeader.setBackground(UITheme.BG_MAIN);
        recentHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));

        JLabel recentTitle = new JLabel("Recent Activity");
        recentTitle.setFont(UITheme.FONT_SUBTITLE);
        recentTitle.setForeground(UITheme.TEXT_PRIMARY);

        JButton viewAllBtn = new JButton("View All Transactions →");
        viewAllBtn.setFont(UITheme.FONT_SMALL_BOLD);
        viewAllBtn.setForeground(UITheme.PRIMARY_BLUE);
        viewAllBtn.setContentAreaFilled(false);
        viewAllBtn.setBorderPainted(false);
        viewAllBtn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        viewAllBtn.addActionListener(e -> mainFrame.switchToTab("TRANSACTIONS"));

        recentHeader.add(recentTitle, BorderLayout.WEST);
        recentHeader.add(viewAllBtn, BorderLayout.EAST);

        recentTxListPanel = new JPanel();
        recentTxListPanel.setLayout(new BoxLayout(recentTxListPanel, BoxLayout.Y_AXIS));
        recentTxListPanel.setBackground(UITheme.BG_MAIN);

        // Assemble Content
        content.add(headerPanel);
        content.add(Box.createVerticalStrut(18));
        content.add(topGrid);
        content.add(Box.createVerticalStrut(16));
        content.add(flowGrid);
        content.add(Box.createVerticalStrut(20));
        content.add(recentHeader);
        content.add(Box.createVerticalStrut(10));
        content.add(recentTxListPanel);

        JScrollPane scrollPane = new JScrollPane(content);
        scrollPane.setBorder(null);
        scrollPane.getVerticalScrollBar().setUnitIncrement(14);
        add(scrollPane, BorderLayout.CENTER);

        refreshData();
    }

    public void refreshData() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        // Update balance display
        if (isBalanceMasked) {
            balanceValueLabel.setText("₹ ••••••••");
            eyeToggleBtn.setText("👁 Show");
        } else {
            BigDecimal bal = accountService.getDirectBalance(user.getUserId());
            balanceValueLabel.setText("₹ " + bal.toPlainString());
            eyeToggleBtn.setText("🔒 Hide");
        }

        // Calculate Inflows & Outflows
        List<Transaction> txs = transactionService.getUserTransactions(user.getUserId());
        BigDecimal inflow = BigDecimal.ZERO;
        BigDecimal outflow = BigDecimal.ZERO;

        for (Transaction t : txs) {
            if (Objects.equals(user.getUserId(), t.getReceiverUserId()) &&
                    (t.getType() == TransactionType.DEPOSIT || t.getType() == TransactionType.RECEIVED
                            || (t.getType() == TransactionType.TRANSFER && !Objects.equals(user.getUserId(), t.getSenderUserId())))) {
                inflow = inflow.add(t.getAmount());
            }
            if (Objects.equals(user.getUserId(), t.getSenderUserId()) &&
                    (t.getType() == TransactionType.EXPENSE || t.getType() == TransactionType.TRANSFER
                            || t.getType() == TransactionType.WITHDRAWAL)) {
                outflow = outflow.add(t.getAmount());
            }
        }
        incomeValueLabel.setText("₹ " + inflow.toPlainString());
        expenseValueLabel.setText("₹ " + outflow.toPlainString());

        // Update Recent Transactions List (Top 5)
        recentTxListPanel.removeAll();
        int count = 0;
        for (Transaction t : txs) {
            if (count++ >= 5) break;
            recentTxListPanel.add(createTransactionRowCard(t, user.getUserId()));
            recentTxListPanel.add(Box.createVerticalStrut(8));
        }
        if (count == 0) {
            JLabel emptyLabel = new JLabel("No transactions yet. Send or top up money to get started.");
            emptyLabel.setFont(UITheme.FONT_BODY);
            emptyLabel.setForeground(UITheme.TEXT_MUTED);
            recentTxListPanel.add(emptyLabel);
        }

        recentTxListPanel.revalidate();
        recentTxListPanel.repaint();
    }

    private JPanel createTransactionRowCard(Transaction t, String currentUserId) {
        RoundedCard row = new RoundedCard(12, UITheme.CARD_BG);
        row.setLayout(new BorderLayout(14, 0));
        row.setBorder(new EmptyBorder(12, 16, 12, 16));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 65));
        row.setCursor(new Cursor(Cursor.HAND_CURSOR));

        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                openReceiptDialogForTransaction(t);
            }
        });

        JPanel left = new JPanel(new GridLayout(2, 1, 0, 2));
        left.setOpaque(false);

        boolean isCredit = Objects.equals(currentUserId, t.getReceiverUserId()) &&
                (t.getType() == TransactionType.RECEIVED || t.getType() == TransactionType.DEPOSIT
                        || (t.getType() == TransactionType.TRANSFER && !Objects.equals(currentUserId, t.getSenderUserId())));

        String title = isCredit ? ("Received from " + t.getSenderName()) : ("Paid to " + t.getReceiverName());
        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(UITheme.FONT_BODY_BOLD);
        titleLabel.setForeground(UITheme.TEXT_PRIMARY);

        String subtitle = t.getCategory().getDisplayName() + " • " +
                t.getTimestamp().format(DateTimeFormatter.ofPattern("dd MMM, hh:mm a"));
        JLabel subLabel = new JLabel(subtitle);
        subLabel.setFont(UITheme.FONT_SMALL);
        subLabel.setForeground(UITheme.TEXT_SECONDARY);

        left.add(titleLabel);
        left.add(subLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);

        BadgeLabel typeBadge = BadgeLabel.forType(t.getType().name(), t.isConsumptionExpense());

        String sign = isCredit ? "+ ₹" : "- ₹";
        JLabel amtLabel = new JLabel(sign + t.getAmount().toPlainString());
        amtLabel.setFont(UITheme.FONT_BODY_BOLD);
        amtLabel.setForeground(isCredit ? UITheme.SUCCESS_EMERALD : UITheme.TEXT_PRIMARY);

        right.add(typeBadge);
        right.add(amtLabel);

        row.add(left, BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    // --- SECTION 15 PROTECTED BALANCE UNMASKING ---
    private void toggleBalanceVisibility() {
        if (!isBalanceMasked) {
            isBalanceMasked = true;
            refreshData();
            return;
        }

        User user = authService.getCurrentUser();
        if (user == null) return;

        SecurityToken token = PasswordVerificationDialog.prompt(
                SwingUtilities.getWindowAncestor(this),
                securityService,
                user.getUserId(),
                "UNMASK_BALANCE",
                "Password verification is required to view confidential account balance."
        );

        if (token != null) {
            try {
                BigDecimal unmasked = accountService.getUnmaskedBalanceWithToken(user.getUserId(), token);
                isBalanceMasked = false;
                balanceValueLabel.setText("₹ " + unmasked.toPlainString());
                eyeToggleBtn.setText("🔒 Hide");
            } catch (SecurityException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Authorization Failed", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    // --- SEND MONEY (WITH PASSWORD REQUIREMENT & REAL-TIME SPENDING LIMIT ALERT) ---
    private void openSendMoneyDialog() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Send Money", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setSize(440, 480);
        dialog.setLocationRelativeTo(this);
        dialog.getContentPane().setBackground(UITheme.CARD_BG);
        dialog.setLayout(new BorderLayout());

        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(22, 26, 22, 26));
        p.setBackground(UITheme.CARD_BG);

        JLabel title = new JLabel("Send Money");
        title.setFont(UITheme.FONT_TITLE);
        title.setForeground(UITheme.TEXT_PRIMARY);

        JTextField idField = new JTextField();
        idField.setBorder(BorderFactory.createTitledBorder("Recipient Mobile Number or FinTrack ID"));

        JTextField amountField = new JTextField();
        amountField.setBorder(BorderFactory.createTitledBorder("Amount (₹)"));

        JComboBox<TransactionCategory> catBox = new JComboBox<>(new TransactionCategory[]{
                TransactionCategory.FOOD, TransactionCategory.SHOPPING, TransactionCategory.TRANSPORT,
                TransactionCategory.BILLS, TransactionCategory.ENTERTAINMENT, TransactionCategory.TRANSFER,
                TransactionCategory.PERSONAL, TransactionCategory.OTHER
        });
        catBox.setBorder(BorderFactory.createTitledBorder("Spending Category"));

        JTextField noteField = new JTextField();
        noteField.setBorder(BorderFactory.createTitledBorder("Payment Note / Purpose"));

        RoundedButton payBtn = RoundedButton.createPrimary("Proceed to Authorize →");
        payBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        payBtn.addActionListener(e -> {
            String recipient = idField.getText().trim();
            String amtStr = amountField.getText().trim();
            if (recipient.isEmpty() || amtStr.isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "Please enter recipient and amount.", "Input Error", JOptionPane.WARNING_MESSAGE);
                return;
            }

            BigDecimal amount;
            try {
                amount = new BigDecimal(amtStr);
                if (amount.compareTo(BigDecimal.ZERO) <= 0) throw new Exception();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(dialog, "Invalid amount. Please enter a valid positive number.", "Input Error", JOptionPane.ERROR_MESSAGE);
                return;
            }

            TransactionCategory selectedCategory = (TransactionCategory) catBox.getSelectedItem();
            boolean isConsumption = selectedCategory != TransactionCategory.TRANSFER;

            // 1. CHECK SPENDING LIMIT IN REAL-TIME & ALERT USER IF EXCEEDED
            Optional<String> limitWarning = spendingAlertService.checkPrePaymentLimitWarning(user.getUserId(), amount, isConsumption);
            if (limitWarning.isPresent()) {
                int choice = JOptionPane.showConfirmDialog(
                        dialog,
                        "<html><body style='width: 320px; font-family: Segoe UI;'>" +
                        "<h3 style='color: #EF4444; margin-bottom: 6px;'>⚠️ SPENDING LIMIT ALERT</h3>" +
                        "<p style='color: #334155;'>" + limitWarning.get() + "</p><br/>" +
                        "<b>Do you still wish to authorize this payment?</b></body></html>",
                        "Spending Limit Warning",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.WARNING_MESSAGE
                );

                if (choice != JOptionPane.YES_OPTION) {
                    JOptionPane.showMessageDialog(dialog, "Payment cancelled to protect your spending limit.", "Payment Cancelled", JOptionPane.INFORMATION_MESSAGE);
                    return;
                }
            }

            // 2. PASSWORD REQUIREMENT FOR EVERY PAYMENT (Section 15)
            SecurityToken token = PasswordVerificationDialog.prompt(
                    dialog, securityService, user.getUserId(), "SEND_MONEY",
                    "Enter your password to authorize payment of ₹" + amount + " to " + recipient
            );

            if (token == null) {
                JOptionPane.showMessageDialog(dialog, "Payment cancelled. No funds were transferred.", "Authorization Cancelled", JOptionPane.INFORMATION_MESSAGE);
                return;
            }

            // 3. EXECUTE PAYMENT ATOMICALLY
            try {
                String idempotency = "send-" + System.currentTimeMillis();
                Receipt receipt = transactionService.sendMoney(
                        user.getUserId(), recipient, amount, selectedCategory,
                        noteField.getText().trim(), idempotency, token, "SEND_MONEY"
                );

                dialog.dispose();
                refreshData();
                mainFrame.refreshAllTabs();
                new ReceiptDialog(SwingUtilities.getWindowAncestor(this), receipt).setVisible(true);

            } catch (Exception ex) {
                JOptionPane.showMessageDialog(dialog, ex.getMessage(), "Payment Failed", JOptionPane.ERROR_MESSAGE);
            }
        });

        p.add(title);
        p.add(Box.createVerticalStrut(14));
        p.add(idField);
        p.add(Box.createVerticalStrut(10));
        p.add(amountField);
        p.add(Box.createVerticalStrut(10));
        p.add(catBox);
        p.add(Box.createVerticalStrut(10));
        p.add(noteField);
        p.add(Box.createVerticalStrut(20));
        p.add(payBtn);

        dialog.add(p, BorderLayout.CENTER);
        dialog.setVisible(true);
    }

    // --- MANDATORY FUNCTIONAL QR SCANNER & PAY ---
    private void openQRScannerDialog() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "FinTrack QR Scanner & Pay", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setSize(520, 560);
        dialog.setLocationRelativeTo(this);
        dialog.getContentPane().setBackground(UITheme.CARD_BG);
        dialog.setLayout(new BorderLayout());

        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(20, 24, 20, 24));
        p.setBackground(UITheme.CARD_BG);

        JLabel title = new JLabel("Scan & Pay");
        title.setFont(UITheme.FONT_TITLE);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel subtitle = new JLabel("Scan official QR code or choose a test merchant code");
        subtitle.setFont(UITheme.FONT_SMALL);
        subtitle.setForeground(UITheme.TEXT_SECONDARY);
        subtitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Visual Viewfinder / Laser Simulation Box
        JPanel scannerBox = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                UITheme.applyAntiAliasing(g);
                Graphics2D g2 = (Graphics2D) g;

                g2.setColor(new Color(15, 23, 42));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);

                // Viewfinder borders
                g2.setColor(UITheme.PRIMARY_BLUE);
                g2.setStroke(new BasicStroke(3f));
                int len = 25;
                g2.drawLine(20, 20, 20 + len, 20);
                g2.drawLine(20, 20, 20, 20 + len);
                g2.drawLine(getWidth() - 20, 20, getWidth() - 20 - len, 20);
                g2.drawLine(getWidth() - 20, 20, getWidth() - 20, 20 + len);
                g2.drawLine(20, getHeight() - 20, 20 + len, getHeight() - 20);
                g2.drawLine(20, getHeight() - 20, 20, getHeight() - 20 - len);
                g2.drawLine(getWidth() - 20, getHeight() - 20, getWidth() - 20 - len, getHeight() - 20);
                g2.drawLine(getWidth() - 20, getHeight() - 20, getWidth() - 20, getHeight() - 20 - len);

                // Laser Line
                g2.setColor(new Color(6, 182, 212, 180));
                g2.setStroke(new BasicStroke(2f));
                int lineY = getHeight() / 2;
                g2.drawLine(25, lineY, getWidth() - 25, lineY);

                g2.setColor(Color.WHITE);
                g2.setFont(UITheme.FONT_BODY_BOLD);
                String msg = "Position QR code within frame";
                int mw = g2.getFontMetrics().stringWidth(msg);
                g2.drawString(msg, (getWidth() - mw) / 2, getHeight() - 35);
            }
        };
        scannerBox.setPreferredSize(new Dimension(340, 200));
        scannerBox.setMaximumSize(new Dimension(380, 200));
        scannerBox.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Demo QR Selector
        JPanel demoSelectPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        demoSelectPanel.setBackground(UITheme.CARD_BG);
        demoSelectPanel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel demoLbl = new JLabel("Demo QR Codes:");
        demoLbl.setFont(UITheme.FONT_SMALL_BOLD);

        JComboBox<String> demoQrCombo = new JComboBox<>(new String[]{
                "Starbucks Store (₹450 - Food)",
                "Uber Mobility (₹280 - Transport)",
                "Priya Sharma (priya@fintrack)",
                "Rahul Verma (rahul@fintrack)"
        });

        RoundedButton scanDemoBtn = RoundedButton.createPrimary("Decode Selected");
        scanDemoBtn.setPreferredSize(new Dimension(130, 32));
        scanDemoBtn.setCornerRadius(8);

        demoSelectPanel.add(demoLbl);
        demoSelectPanel.add(demoQrCombo);
        demoSelectPanel.add(scanDemoBtn);

        RoundedButton uploadBtn = RoundedButton.createSecondary("📁 Upload QR Code Image from PC");
        uploadBtn.setMaximumSize(new Dimension(340, 38));
        uploadBtn.setAlignmentX(Component.CENTER_ALIGNMENT);

        scanDemoBtn.addActionListener(e -> {
            int idx = demoQrCombo.getSelectedIndex();
            String uri;
            if (idx == 0) {
                uri = QRCodeUtil.buildPaymentUri("starbucks@fintrack", "Starbucks Coffee #412", "450.00");
            } else if (idx == 1) {
                uri = QRCodeUtil.buildPaymentUri("uber@fintrack", "Uber Rides India", "280.00");
            } else if (idx == 2) {
                uri = QRCodeUtil.buildPaymentUri("priya@fintrack", "Priya Sharma", "500.00");
            } else {
                uri = QRCodeUtil.buildPaymentUri("rahul@fintrack", "Rahul Verma", "350.00");
            }
            processDecodedQR(dialog, uri, user);
        });

        uploadBtn.addActionListener(e -> {
            JFileChooser fileChooser = new JFileChooser();
            fileChooser.setDialogTitle("Select QR Code Image");
            int res = fileChooser.showOpenDialog(dialog);
            if (res == JFileChooser.APPROVE_OPTION) {
                File file = fileChooser.getSelectedFile();
                try {
                    String uri = QRCodeUtil.decodeQRImage(file);
                    processDecodedQR(dialog, uri, user);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(dialog, "Failed to decode QR image: " + ex.getMessage(), "Scanner Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        p.add(title);
        p.add(Box.createVerticalStrut(4));
        p.add(subtitle);
        p.add(Box.createVerticalStrut(16));
        p.add(scannerBox);
        p.add(Box.createVerticalStrut(18));
        p.add(demoSelectPanel);
        p.add(Box.createVerticalStrut(14));
        p.add(uploadBtn);

        dialog.add(p, BorderLayout.CENTER);
        dialog.setVisible(true);
    }

    private void processDecodedQR(JDialog scannerDialog, String decodedUri, User user) {
        Map<String, String> data = QRCodeUtil.parsePaymentUri(decodedUri);
        String recipientId = data.get("id");
        String name = data.getOrDefault("name", recipientId);
        String presetAmount = data.getOrDefault("am", "");

        if (recipientId == null || recipientId.trim().isEmpty()) {
            JOptionPane.showMessageDialog(scannerDialog, "Invalid QR content. No FinTrack payment ID detected.", "Security Rejection", JOptionPane.ERROR_MESSAGE);
            return;
        }

        JTextField amtField = new JTextField(presetAmount);
        Object[] message = {
                "Scanned Recipient: " + name,
                "FinTrack Payment ID: " + recipientId,
                "Enter Amount (₹):", amtField
        };

        int option = JOptionPane.showConfirmDialog(scannerDialog, message, "Confirm QR Payment", JOptionPane.OK_CANCEL_OPTION);
        if (option != JOptionPane.OK_OPTION) {
            return;
        }

        String amtStr = amtField.getText().trim();
        BigDecimal amount;
        try {
            amount = new BigDecimal(amtStr);
            if (amount.compareTo(BigDecimal.ZERO) <= 0) throw new Exception();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(scannerDialog, "Invalid amount entered.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        boolean isConsumption = !recipientId.endsWith("@fintrack") || recipientId.contains("starbucks") || recipientId.contains("uber");

        // 1. REAL-TIME SPENDING LIMIT CHECK & WARNING
        Optional<String> limitWarning = spendingAlertService.checkPrePaymentLimitWarning(user.getUserId(), amount, isConsumption);
        if (limitWarning.isPresent()) {
            int choice = JOptionPane.showConfirmDialog(
                    scannerDialog,
                    "<html><body style='width: 320px; font-family: Segoe UI;'>" +
                    "<h3 style='color: #EF4444; margin-bottom: 6px;'>⚠️ SPENDING LIMIT ALERT</h3>" +
                    "<p style='color: #334155;'>" + limitWarning.get() + "</p><br/>" +
                    "<b>Do you still wish to authorize this QR payment?</b></body></html>",
                    "Spending Limit Warning",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );

            if (choice != JOptionPane.YES_OPTION) {
                JOptionPane.showMessageDialog(scannerDialog, "QR Payment cancelled to maintain your spending limit.", "Cancelled", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
        }

        // 2. PASSWORD REQUIREMENT FOR EVERY QR PAYMENT
        SecurityToken token = PasswordVerificationDialog.prompt(
                scannerDialog, securityService, user.getUserId(), "QR_PAY",
                "Enter your password to authorize QR payment of ₹" + amount + " to " + name
        );

        if (token == null) {
            JOptionPane.showMessageDialog(scannerDialog, "QR payment authorization cancelled. No funds transferred.", "Cancelled", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        try {
            TransactionCategory cat = recipientId.contains("starbucks") ? TransactionCategory.FOOD :
                    (recipientId.contains("uber") ? TransactionCategory.TRANSPORT : TransactionCategory.TRANSFER);

            Receipt receipt = transactionService.sendMoney(
                    user.getUserId(), recipientId, amount, cat, "QR Scan Payment to " + name,
                    "qr-" + System.currentTimeMillis(), token, "QR_PAY"
            );

            scannerDialog.dispose();
            refreshData();
            mainFrame.refreshAllTabs();
            new ReceiptDialog(SwingUtilities.getWindowAncestor(this), receipt).setVisible(true);

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(scannerDialog, ex.getMessage(), "Payment Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // --- PERSONAL QR CODE & RECEIVE MONEY ---
    private void openPersonalQRDialog() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "My FinTrack QR Code", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setSize(420, 520);
        dialog.setLocationRelativeTo(this);
        dialog.getContentPane().setBackground(UITheme.CARD_BG);
        dialog.setLayout(new BorderLayout());

        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(24, 24, 24, 24));
        p.setBackground(UITheme.CARD_BG);

        JLabel title = new JLabel("My Payment QR");
        title.setFont(UITheme.FONT_TITLE);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel sub = new JLabel("Share this QR code with others to receive money");
        sub.setFont(UITheme.FONT_SMALL);
        sub.setForeground(UITheme.TEXT_SECONDARY);
        sub.setAlignmentX(Component.CENTER_ALIGNMENT);

        String paymentUri = QRCodeUtil.buildPaymentUri(user.getPaymentId(), user.getFullName(), null);
        BufferedImage qrImg = QRCodeUtil.generateQRCodeImage(paymentUri, 220);
        JLabel qrLabel = new JLabel(new ImageIcon(qrImg));
        qrLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel idLabel = new JLabel(user.getPaymentId());
        idLabel.setFont(UITheme.FONT_SUBTITLE);
        idLabel.setForeground(UITheme.PRIMARY_BLUE);
        idLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        RoundedButton copyBtn = RoundedButton.createSecondary("📋 Copy Payment ID");
        copyBtn.setMaximumSize(new Dimension(200, 36));
        copyBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        copyBtn.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(user.getPaymentId()), null);
            copyBtn.setText("Copied to Clipboard!");
        });

        p.add(title);
        p.add(Box.createVerticalStrut(4));
        p.add(sub);
        p.add(Box.createVerticalStrut(18));
        p.add(qrLabel);
        p.add(Box.createVerticalStrut(14));
        p.add(idLabel);
        p.add(Box.createVerticalStrut(16));
        p.add(copyBtn);

        dialog.add(p, BorderLayout.CENTER);
        dialog.setVisible(true);
    }

    // --- CONTACTS & CHAT DIALOG ---
    private void openContactsChatDialog() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Contacts & Payment Chat", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setSize(750, 520);
        dialog.setLocationRelativeTo(this);
        dialog.getContentPane().setBackground(UITheme.CARD_BG);
        dialog.setLayout(new BorderLayout());

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        split.setDividerLocation(260);
        split.setBorder(null);

        JPanel contactsPanel = new JPanel(new BorderLayout());
        contactsPanel.setBackground(UITheme.BG_MAIN);
        JLabel cTitle = new JLabel(" Contacts");
        cTitle.setFont(UITheme.FONT_SUBTITLE);
        cTitle.setBorder(new EmptyBorder(12, 14, 12, 14));
        contactsPanel.add(cTitle, BorderLayout.NORTH);

        DefaultListModel<Contact> contactModel = new DefaultListModel<>();
        for (Contact c : contactDao.findByOwnerUserId(user.getUserId())) {
            contactModel.addElement(c);
        }

        JList<Contact> contactList = new JList<>(contactModel);
        contactList.setCellRenderer((list, val, idx, isSel, cellHasFocus) -> {
            JPanel item = new JPanel(new BorderLayout(10, 0));
            item.setBackground(isSel ? new Color(224, 231, 255) : UITheme.CARD_BG);
            item.setBorder(new EmptyBorder(10, 14, 10, 14));

            JLabel nameLbl = new JLabel(val.getName());
            nameLbl.setFont(UITheme.FONT_BODY_BOLD);
            JLabel idLbl = new JLabel(val.getPaymentId());
            idLbl.setFont(UITheme.FONT_SMALL);
            idLbl.setForeground(UITheme.TEXT_SECONDARY);

            JPanel textP = new JPanel(new GridLayout(2, 1));
            textP.setOpaque(false);
            textP.add(nameLbl);
            textP.add(idLbl);

            item.add(textP, BorderLayout.CENTER);
            return item;
        });

        contactsPanel.add(new JScrollPane(contactList), BorderLayout.CENTER);

        JPanel chatArea = new JPanel(new BorderLayout());
        chatArea.setBackground(UITheme.CARD_BG);

        JLabel selectHint = new JLabel("Select a contact to start conversation and send payment requests", SwingConstants.CENTER);
        selectHint.setFont(UITheme.FONT_BODY);
        selectHint.setForeground(UITheme.TEXT_MUTED);
        chatArea.add(selectHint, BorderLayout.CENTER);

        contactList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && contactList.getSelectedValue() != null) {
                Contact selected = contactList.getSelectedValue();
                loadConversationView(chatArea, user, selected, dialog);
            }
        });

        if (!contactModel.isEmpty()) {
            contactList.setSelectedIndex(0);
        }

        split.setLeftComponent(contactsPanel);
        split.setRightComponent(chatArea);

        dialog.add(split, BorderLayout.CENTER);
        dialog.setVisible(true);
    }

    private void loadConversationView(JPanel chatContainer, User user, Contact contact, JDialog parentDialog) {
        chatContainer.removeAll();

        JPanel chatHeader = new JPanel(new BorderLayout());
        chatHeader.setBackground(new Color(248, 250, 252));
        chatHeader.setBorder(new EmptyBorder(10, 16, 10, 16));

        JLabel cName = new JLabel(contact.getName() + " (" + contact.getPaymentId() + ")");
        cName.setFont(UITheme.FONT_SUBTITLE);

        RoundedButton requestBtn = RoundedButton.createSecondary("₹ Request Money");
        requestBtn.setPreferredSize(new Dimension(130, 32));
        requestBtn.addActionListener(e -> {
            String amtStr = JOptionPane.showInputDialog(parentDialog, "Enter requested amount (₹):", "Request Payment", JOptionPane.PLAIN_MESSAGE);
            if (amtStr != null && !amtStr.trim().isEmpty()) {
                try {
                    BigDecimal reqAmt = new BigDecimal(amtStr.trim());
                    String note = JOptionPane.showInputDialog(parentDialog, "Enter reason / purpose:", "Request Payment", JOptionPane.PLAIN_MESSAGE);
                    ChatMessage reqMsg = new ChatMessage(
                            "msg-" + System.currentTimeMillis(), user.getUserId(), contact.getContactUserId(),
                            (note != null ? note : "Payment Request"), LocalDateTime.now(), true, reqAmt, "PENDING", null
                    );
                    chatDao.save(reqMsg);
                    loadConversationView(chatContainer, user, contact, parentDialog);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(parentDialog, "Invalid amount entered.", "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        chatHeader.add(cName, BorderLayout.WEST);
        chatHeader.add(requestBtn, BorderLayout.EAST);

        JPanel msgListPanel = new JPanel();
        msgListPanel.setLayout(new BoxLayout(msgListPanel, BoxLayout.Y_AXIS));
        msgListPanel.setBackground(UITheme.CARD_BG);
        msgListPanel.setBorder(new EmptyBorder(12, 16, 12, 16));

        List<ChatMessage> conv = chatDao.findConversation(user.getUserId(), contact.getContactUserId());
        for (ChatMessage m : conv) {
            boolean isMe = m.getSenderUserId().equals(user.getUserId());
            JPanel bubble = createChatBubble(m, isMe, user, parentDialog, () -> loadConversationView(chatContainer, user, contact, parentDialog));
            msgListPanel.add(bubble);
            msgListPanel.add(Box.createVerticalStrut(10));
        }

        JScrollPane msgScroll = new JScrollPane(msgListPanel);
        msgScroll.setBorder(null);

        JPanel inputPanel = new JPanel(new BorderLayout(8, 0));
        inputPanel.setBackground(UITheme.CARD_BG);
        inputPanel.setBorder(new EmptyBorder(10, 16, 10, 16));

        JTextField inputField = new JTextField();
        RoundedButton sendMsgBtn = RoundedButton.createPrimary("Send");
        sendMsgBtn.setPreferredSize(new Dimension(80, 34));

        sendMsgBtn.addActionListener(e -> {
            String text = inputField.getText().trim();
            if (!text.isEmpty()) {
                ChatMessage newMsg = new ChatMessage(
                        "msg-" + System.currentTimeMillis(), user.getUserId(), contact.getContactUserId(),
                        text, LocalDateTime.now(), false, null, null, null
                );
                chatDao.save(newMsg);
                inputField.setText("");
                loadConversationView(chatContainer, user, contact, parentDialog);
            }
        });

        inputPanel.add(inputField, BorderLayout.CENTER);
        inputPanel.add(sendMsgBtn, BorderLayout.EAST);

        chatContainer.add(chatHeader, BorderLayout.NORTH);
        chatContainer.add(msgScroll, BorderLayout.CENTER);
        chatContainer.add(inputPanel, BorderLayout.SOUTH);

        chatContainer.revalidate();
        chatContainer.repaint();
    }

    private JPanel createChatBubble(ChatMessage m, boolean isMe, User currentUser, JDialog parentDialog, Runnable onSettled) {
        JPanel wrapper = new JPanel(new FlowLayout(isMe ? FlowLayout.RIGHT : FlowLayout.LEFT));
        wrapper.setOpaque(false);

        if (m.isPaymentRequest()) {
            RoundedCard reqCard = new RoundedCard(12, isMe ? new Color(238, 242, 255) : new Color(254, 243, 199));
            reqCard.setLayout(new BoxLayout(reqCard, BoxLayout.Y_AXIS));
            reqCard.setBorder(new EmptyBorder(10, 14, 10, 14));

            JLabel reqLabel = new JLabel((isMe ? "You requested: " : "Requested from you: ") + "₹" + m.getRequestAmount());
            reqLabel.setFont(UITheme.FONT_BODY_BOLD);
            JLabel noteLabel = new JLabel(m.getText());
            noteLabel.setFont(UITheme.FONT_SMALL);

            reqCard.add(reqLabel);
            reqCard.add(noteLabel);
            reqCard.add(Box.createVerticalStrut(6));

            if ("PAID".equalsIgnoreCase(m.getRequestStatus())) {
                JLabel paidLabel = new JLabel("✓ Settled (" + m.getReferenceNumber() + ")");
                paidLabel.setFont(UITheme.FONT_SMALL_BOLD);
                paidLabel.setForeground(UITheme.SUCCESS_EMERALD);
                reqCard.add(paidLabel);
            } else if (!isMe && "PENDING".equalsIgnoreCase(m.getRequestStatus())) {
                RoundedButton payNowBtn = RoundedButton.createSuccess("Pay Now");
                payNowBtn.setPreferredSize(new Dimension(90, 28));
                payNowBtn.setCornerRadius(6);
                payNowBtn.addActionListener(e -> {
                    // Password requirement for chat request settlement
                    SecurityToken token = PasswordVerificationDialog.prompt(
                            parentDialog, securityService, currentUser.getUserId(), "PAY_REQUEST",
                            "Enter your password to settle payment request of ₹" + m.getRequestAmount()
                    );
                    if (token != null) {
                        try {
                            Receipt r = transactionService.settlePaymentRequest(currentUser.getUserId(), m.getMessageId(), token);
                            refreshData();
                            mainFrame.refreshAllTabs();
                            onSettled.run();
                            new ReceiptDialog(parentDialog, r).setVisible(true);
                        } catch (Exception ex) {
                            JOptionPane.showMessageDialog(parentDialog, ex.getMessage(), "Settlement Failed", JOptionPane.ERROR_MESSAGE);
                        }
                    }
                });
                reqCard.add(payNowBtn);
            } else {
                JLabel pendingLbl = new JLabel("⏳ Pending settlement");
                pendingLbl.setFont(UITheme.FONT_SMALL);
                pendingLbl.setForeground(UITheme.WARNING_AMBER);
                reqCard.add(pendingLbl);
            }

            wrapper.add(reqCard);
        } else {
            RoundedCard bubble = new RoundedCard(12, isMe ? UITheme.PRIMARY_BLUE : new Color(241, 245, 249));
            bubble.setLayout(new BorderLayout());
            bubble.setBorder(new EmptyBorder(8, 12, 8, 12));

            JLabel msgText = new JLabel("<html><body style='max-width: 260px;'>" + m.getText() + "</body></html>");
            msgText.setFont(UITheme.FONT_BODY);
            msgText.setForeground(isMe ? Color.WHITE : UITheme.TEXT_PRIMARY);

            bubble.add(msgText, BorderLayout.CENTER);
            wrapper.add(bubble);
        }

        return wrapper;
    }

    // --- TOP UP / DEPOSIT DIALOG ---
    private void openDepositDialog() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        String amtStr = JOptionPane.showInputDialog(this, "Enter Top-up Amount (₹):", "Top Up Wallet", JOptionPane.PLAIN_MESSAGE);
        if (amtStr != null && !amtStr.trim().isEmpty()) {
            try {
                BigDecimal amt = new BigDecimal(amtStr.trim());
                Receipt r = accountService.depositFunds(user.getUserId(), amt, "HDFC NetBanking");
                refreshData();
                mainFrame.refreshAllTabs();
                new ReceiptDialog(SwingUtilities.getWindowAncestor(this), r).setVisible(true);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Top-up Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void openReceiptDialogForTransaction(Transaction t) {
        Receipt r = new Receipt(
                t.getReferenceNumber(), t.getTransactionId(), t.getSenderName(),
                t.getReceiverName(), t.getSenderUserId(), t.getReceiverUserId(),
                t.getAmount(), BigDecimal.ZERO, t.getCategory(), t.getNote(),
                t.getTimestamp(), "FinTrack Record", t.getStatus()
        );
        new ReceiptDialog(SwingUtilities.getWindowAncestor(this), r).setVisible(true);
    }
}
