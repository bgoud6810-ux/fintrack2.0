package fintrack.ui;

import fintrack.dao.*;
import fintrack.dao.jdbc.*;
import fintrack.model.User;
import fintrack.service.*;
import fintrack.ui.panels.HomePanel;
import fintrack.ui.panels.InsightsPanel;
import fintrack.ui.panels.TransactionsPanel;
import fintrack.util.DatabaseConnection;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.HashMap;
import java.util.Map;

/**
 * Main application window for FinTrack — Premium Dashboard.
 *
 * Contains the three main navigation sections: HOME, TRANSACTIONS, and
 * INSIGHTS.
 * All existing navigation, tab switching, service wiring, and sign-out behavior
 * are preserved. Only the visual shell is modernized:
 * - Deep navy (#111827) sidebar
 * - Emerald (#087F5B) active-tab indicator
 * - Refined spacing, typography, and hover states
 */
public class MainFrame extends JFrame {

    private final LoginFrame loginFrame;

    // Services
    private final AuthService authService;
    private final AccountService accountService;
    private final TransactionService transactionService;
    private final SecurityService securityService;
    private final SpendingAlertService spendingAlertService;
    private final BudgetService budgetService;
    private final AnalyticsService analyticsService;
    private final ContactDao contactDao;
    private final ChatDao chatDao;

    // Navigation and Panels
    private CardLayout cardLayout;
    private JPanel mainContentCardPanel;
    private HomePanel homePanel;
    private TransactionsPanel transactionsPanel;
    private InsightsPanel insightsPanel;

    private String currentTab = "HOME";
    private final Map<String, JPanel> navButtons = new HashMap<>();

    public MainFrame() {
        this(null, null, null);
    }

    public MainFrame(LoginFrame loginFrame, AuthService authService, User user) {
        super("FinTrack – Pay Smart. Spend Wise. Stay Secure.");
        this.loginFrame = loginFrame;

        UserDao userDao;
        AccountDao accountDao;
        TransactionDao transactionDao;
        SpendingLimitDao spendingLimitDao;
        BudgetDao budgetDao;

        if (DatabaseConnection.isConfigured()) {
            userDao = new JdbcUserDao();
            accountDao = new JdbcAccountDao();
            transactionDao = new JdbcTransactionDao();
            spendingLimitDao = new JdbcSpendingLimitDao();
            budgetDao = new JdbcBudgetDao();
            this.contactDao = new JdbcContactDao();
            this.chatDao = new JdbcChatDao();
            this.authService = authService != null ? authService
                    : new AuthService(userDao, accountDao, new JdbcSecurityStateDao());
        } else {
            InMemoryDataStore dataStore = InMemoryDataStore.getInstance();
            userDao = dataStore.getUserDao();
            accountDao = dataStore.getAccountDao();
            transactionDao = dataStore.getTransactionDao();
            spendingLimitDao = dataStore.getSpendingLimitDao();
            budgetDao = dataStore.getBudgetDao();
            this.contactDao = dataStore.getContactDao();
            this.chatDao = dataStore.getChatDao();
            this.authService = authService != null ? authService : new AuthService(userDao, accountDao);
        }

        this.securityService = new SecurityService(userDao);
        if (user != null) {
            this.authService.setCurrentUser(user);
        }

        this.accountService = new AccountService(accountDao, transactionDao, securityService);
        this.spendingAlertService = new SpendingAlertService(spendingLimitDao, transactionDao);
        this.transactionService = new TransactionService(userDao, accountDao,
                transactionDao, this.chatDao, securityService, spendingAlertService);
        this.budgetService = new BudgetService(budgetDao, transactionDao);
        this.analyticsService = new AnalyticsService(transactionDao);

        initUI();
    }

    private void initUI() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1280, 820);
        setMinimumSize(new Dimension(1080, 720));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UITheme.BG_MAIN);

        // Modern Deep Navy Sidebar (Navigation with ONLY 3 SECTIONS)
        JPanel sidebar = createSidebar();
        root.add(sidebar, BorderLayout.WEST);

        // Content Area (CardLayout for HOME, TRANSACTIONS, INSIGHTS)
        cardLayout = new CardLayout();
        mainContentCardPanel = new JPanel(cardLayout);

        homePanel = new HomePanel(this, authService, accountService, transactionService, securityService,
                spendingAlertService, contactDao, chatDao);

        transactionsPanel = new TransactionsPanel(this, authService, accountService, transactionService);

        insightsPanel = new InsightsPanel(this, authService, spendingAlertService, budgetService,
                analyticsService, securityService);

        mainContentCardPanel.add(homePanel, "HOME");
        mainContentCardPanel.add(transactionsPanel, "TRANSACTIONS");
        mainContentCardPanel.add(insightsPanel, "INSIGHTS");

        root.add(mainContentCardPanel, BorderLayout.CENTER);

        setContentPane(root);
        switchToTab("HOME");
    }

    private JPanel createSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BorderLayout());
        sidebar.setPreferredSize(new Dimension(250, 0));
        sidebar.setBackground(UITheme.NAVY_PRIMARY);
        sidebar.setBorder(new EmptyBorder(28, 20, 28, 20));

        // Top Brand Header
        JPanel brandPanel = new JPanel();
        brandPanel.setLayout(new BoxLayout(brandPanel, BoxLayout.Y_AXIS));
        brandPanel.setOpaque(false);

        JLabel brandMark = new JLabel("FT");
        brandMark.setFont(new Font("Segoe UI", Font.BOLD, 28));
        brandMark.setForeground(UITheme.EMERALD_GREEN);
        brandMark.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel logoLabel = new JLabel("FinTrack");
        logoLabel.setFont(new Font("Segoe UI", Font.BOLD, 22));
        logoLabel.setForeground(UITheme.WHITE);
        logoLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel brandTagline = new JLabel("Pay Smart. Spend Wise.");
        brandTagline.setFont(UITheme.FONT_SMALL);
        brandTagline.setForeground(new Color(107, 114, 128));
        brandTagline.setAlignmentX(Component.LEFT_ALIGNMENT);

        brandPanel.add(brandMark);
        brandPanel.add(Box.createVerticalStrut(2));
        brandPanel.add(logoLabel);
        brandPanel.add(Box.createVerticalStrut(4));
        brandPanel.add(brandTagline);
        brandPanel.add(Box.createVerticalStrut(40));

        // Navigation Items Area (EXACTLY 3 SECTIONS ONLY)
        JPanel navList = new JPanel();
        navList.setLayout(new BoxLayout(navList, BoxLayout.Y_AXIS));
        navList.setOpaque(false);

        navList.add(createNavItem("HOME", "Dashboard"));
        navList.add(Box.createVerticalStrut(8));
        navList.add(createNavItem("TRANSACTIONS", "Transactions"));
        navList.add(Box.createVerticalStrut(8));
        navList.add(createNavItem("INSIGHTS", "Financial Insights"));

        // User Profile & Sign Out at Bottom
        JPanel bottomUserPanel = createBottomUserProfile();

        sidebar.add(brandPanel, BorderLayout.NORTH);
        sidebar.add(navList, BorderLayout.CENTER);
        sidebar.add(bottomUserPanel, BorderLayout.SOUTH);

        return sidebar;
    }

    private JPanel createNavItem(String tabId, String labelText) {
        JPanel item = new JPanel(new BorderLayout());
        item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        item.setPreferredSize(new Dimension(210, 48));
        item.setOpaque(false);
        item.setCursor(new Cursor(Cursor.HAND_CURSOR));
        item.setBorder(new EmptyBorder(0, 16, 0, 16));

        JLabel iconLbl = new JLabel(navIcon(tabId));
        iconLbl.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 18));
        iconLbl.setPreferredSize(new Dimension(24, 24));
        item.add(iconLbl, BorderLayout.WEST);

        JLabel lbl = new JLabel(labelText);
        lbl.setFont(UITheme.FONT_BODY_BOLD);
        lbl.setForeground(new Color(156, 163, 175));
        item.add(lbl, BorderLayout.CENTER);

        item.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                switchToTab(tabId);
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                if (!tabId.equals(currentTab)) {
                    item.setBackground(new Color(31, 41, 55));
                    item.setOpaque(true);
                    item.repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (!tabId.equals(currentTab)) {
                    item.setOpaque(false);
                    item.repaint();
                }
            }
        });

        navButtons.put(tabId, item);
        return item;
    }

    private String navIcon(String tabId) {
        switch (tabId) {
            case "HOME":
                return "🏠";
            case "TRANSACTIONS":
                return "⇄";
            case "INSIGHTS":
                return "📊";
            default:
                return "•";
        }
    }

    public void switchToTab(String tabId) {
        this.currentTab = tabId;
        cardLayout.show(mainContentCardPanel, tabId);

        // Update active highlights
        for (Map.Entry<String, JPanel> entry : navButtons.entrySet()) {
            JPanel p = entry.getValue();
            Component[] comps = p.getComponents();
            JLabel lbl = null;
            JLabel iconLbl = null;
            for (Component c : comps) {
                if (c instanceof JLabel) {
                    if (iconLbl == null)
                        iconLbl = (JLabel) c;
                    else
                        lbl = (JLabel) c;
                }
            }
            // Fallback: last JLabel is the text label
            if (lbl == null && comps.length > 0 && comps[comps.length - 1] instanceof JLabel) {
                lbl = (JLabel) comps[comps.length - 1];
            }

            if (entry.getKey().equals(tabId)) {
                // Active: emerald left accent + emerald text
                p.setBackground(new Color(31, 41, 55));
                p.setOpaque(true);
                if (lbl != null)
                    lbl.setForeground(UITheme.EMERALD_GREEN);
                if (iconLbl != null)
                    iconLbl.setForeground(UITheme.EMERALD_GREEN);
            } else {
                p.setOpaque(false);
                if (lbl != null)
                    lbl.setForeground(new Color(156, 163, 175));
                if (iconLbl != null)
                    iconLbl.setForeground(new Color(107, 114, 128));
            }
            p.repaint();
        }

        refreshCurrentTab();
    }

    private JPanel createBottomUserProfile() {
        JPanel p = new JPanel(new BorderLayout(12, 0));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(51, 65, 85)),
                new EmptyBorder(18, 0, 0, 0)));

        User user = authService.getCurrentUser();
        String uName = user != null ? user.getFullName() : "User";
        String uId = user != null ? user.getPaymentId() : "demo@fintrack";

        JPanel textP = new JPanel(new GridLayout(2, 1));
        textP.setOpaque(false);
        JLabel nameLbl = new JLabel(uName);
        nameLbl.setFont(UITheme.FONT_BODY_BOLD);
        nameLbl.setForeground(UITheme.WHITE);

        JLabel idLbl = new JLabel(uId);
        idLbl.setFont(UITheme.FONT_SMALL);
        idLbl.setForeground(new Color(107, 114, 128));

        textP.add(nameLbl);
        textP.add(idLbl);

        // Sign Out Button — subtle text style
        JButton signOutBtn = new JButton("Sign Out");
        signOutBtn.setFont(UITheme.FONT_SMALL_BOLD);
        signOutBtn.setForeground(new Color(248, 113, 113));
        signOutBtn.setBackground(new Color(31, 41, 55));
        signOutBtn.setBorder(new EmptyBorder(6, 12, 6, 12));
        signOutBtn.setFocusPainted(false);
        signOutBtn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        signOutBtn.addActionListener(e -> {
            authService.logout();
            this.dispose();
            if (loginFrame != null) {
                loginFrame.onUserSignedOut();
            } else {
                LoginFrame lf = new LoginFrame();
                lf.setVisible(true);
            }
        });

        p.add(textP, BorderLayout.CENTER);
        p.add(signOutBtn, BorderLayout.EAST);

        return p;
    }

    public void refreshAllTabs() {
        homePanel.refreshData();
        transactionsPanel.refreshData();
        insightsPanel.refreshData();
    }

    private void refreshCurrentTab() {
        if ("HOME".equals(currentTab)) {
            homePanel.refreshData();
        } else if ("TRANSACTIONS".equals(currentTab)) {
            transactionsPanel.refreshData();
        } else if ("INSIGHTS".equals(currentTab)) {
            insightsPanel.refreshData();
        }
    }
}
