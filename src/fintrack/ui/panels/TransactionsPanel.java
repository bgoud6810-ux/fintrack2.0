package fintrack.ui.panels;

import fintrack.model.Receipt;
import fintrack.model.Transaction;
import fintrack.model.TransactionType;
import fintrack.model.User;
import fintrack.service.AccountService;
import fintrack.service.AuthService;
import fintrack.service.TransactionService;
import fintrack.ui.MainFrame;
import fintrack.ui.UITheme;
import fintrack.ui.components.BadgeLabel;
import fintrack.ui.components.ReceiptDialog;
import fintrack.ui.components.RoundedButton;
import fintrack.ui.components.RoundedCard;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * TRANSACTIONS SECTION: Complete financial activity history, multi-criteria filtering,
 * visual classification badges, and digital receipt viewer.
 */
public class TransactionsPanel extends JPanel {

    private final MainFrame mainFrame;
    private final AuthService authService;
    private final AccountService accountService;
    private final TransactionService transactionService;

    private JTable transactionTable;
    private DefaultTableModel tableModel;
    private List<Transaction> currentDisplayedList = new ArrayList<>();

    private JTextField searchField;
    private JComboBox<String> typeFilterCombo;
    private JComboBox<String> dateFilterCombo;
    private JLabel totalTransactionsCountLabel;

    public TransactionsPanel(MainFrame mainFrame, AuthService authService, AccountService accountService, TransactionService transactionService) {
        this.mainFrame = mainFrame;
        this.authService = authService;
        this.accountService = accountService;
        this.transactionService = transactionService;

        initUI();
    }

    private void initUI() {
        setLayout(new BorderLayout());
        setBackground(UITheme.BG_MAIN);
        setBorder(new EmptyBorder(24, 28, 24, 28));

        // 1. Top Bar: Title & Filter Controls
        JPanel topContainer = new JPanel();
        topContainer.setLayout(new BoxLayout(topContainer, BoxLayout.Y_AXIS));
        topContainer.setBackground(UITheme.BG_MAIN);

        JPanel headerRow = new JPanel(new BorderLayout());
        headerRow.setBackground(UITheme.BG_MAIN);

        JLabel titleLabel = new JLabel("Transactions History");
        titleLabel.setFont(UITheme.FONT_TITLE);
        titleLabel.setForeground(UITheme.TEXT_PRIMARY);

        totalTransactionsCountLabel = new JLabel("0 Total Records");
        totalTransactionsCountLabel.setFont(UITheme.FONT_BODY);
        totalTransactionsCountLabel.setForeground(UITheme.TEXT_SECONDARY);

        headerRow.add(titleLabel, BorderLayout.WEST);
        headerRow.add(totalTransactionsCountLabel, BorderLayout.EAST);

        // Filter Bar Card
        RoundedCard filterCard = new RoundedCard(14, UITheme.CARD_BG);
        filterCard.setLayout(new FlowLayout(FlowLayout.LEFT, 14, 10));
        filterCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));

        searchField = new JTextField(16);
        searchField.putClientProperty("JTextField.placeholderText", "Search note, recipient, ref...");
        searchField.setFont(UITheme.FONT_BODY);

        typeFilterCombo = new JComboBox<>(new String[]{
                "All Types", "Consumption Expenses", "Peer Transfers", "Received Funds", "Deposits"
        });
        typeFilterCombo.setFont(UITheme.FONT_SMALL_BOLD);

        dateFilterCombo = new JComboBox<>(new String[]{
                "All Time", "Today", "Past 7 Days", "This Month"
        });
        dateFilterCombo.setFont(UITheme.FONT_SMALL_BOLD);

        RoundedButton applyBtn = RoundedButton.createPrimary("Filter");
        applyBtn.setPreferredSize(new Dimension(80, 32));
        applyBtn.addActionListener(e -> applyFilters());

        RoundedButton resetBtn = RoundedButton.createSecondary("Reset");
        resetBtn.setPreferredSize(new Dimension(75, 32));
        resetBtn.addActionListener(e -> {
            searchField.setText("");
            typeFilterCombo.setSelectedIndex(0);
            dateFilterCombo.setSelectedIndex(0);
            applyFilters();
        });

        filterCard.add(new JLabel("Search:"));
        filterCard.add(searchField);
        filterCard.add(new JLabel("Type:"));
        filterCard.add(typeFilterCombo);
        filterCard.add(new JLabel("Date:"));
        filterCard.add(dateFilterCombo);
        filterCard.add(applyBtn);
        filterCard.add(resetBtn);

        topContainer.add(headerRow);
        topContainer.add(Box.createVerticalStrut(14));
        topContainer.add(filterCard);
        topContainer.add(Box.createVerticalStrut(16));

        // 2. Modern Transaction Table
        String[] columns = {"Ref ID", "Date & Time", "Description / Counterparty", "Category", "Type", "Status", "Amount (₹)"};
        tableModel = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        transactionTable = new JTable(tableModel);
        transactionTable.setFont(UITheme.FONT_BODY);
        transactionTable.setRowHeight(42);
        transactionTable.setShowVerticalLines(false);
        transactionTable.setGridColor(new Color(241, 245, 249));
        transactionTable.setSelectionBackground(new Color(238, 242, 255));
        transactionTable.setSelectionForeground(UITheme.TEXT_PRIMARY);

        transactionTable.getTableHeader().setFont(UITheme.FONT_SMALL_BOLD);
        transactionTable.getTableHeader().setBackground(new Color(248, 250, 252));
        transactionTable.getTableHeader().setForeground(UITheme.TEXT_SECONDARY);
        transactionTable.getTableHeader().setPreferredSize(new Dimension(0, 38));

        // Center align reference and status
        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(JLabel.CENTER);
        transactionTable.getColumnModel().getColumn(0).setCellRenderer(centerRenderer);
        transactionTable.getColumnModel().getColumn(4).setCellRenderer(centerRenderer);
        transactionTable.getColumnModel().getColumn(5).setCellRenderer(centerRenderer);

        // Right align Amount
        DefaultTableCellRenderer rightRenderer = new DefaultTableCellRenderer();
        rightRenderer.setHorizontalAlignment(JLabel.RIGHT);
        transactionTable.getColumnModel().getColumn(6).setCellRenderer(rightRenderer);

        // Double-click row to open Receipt Dialog
        transactionTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int selected = transactionTable.getSelectedRow();
                    if (selected != -1 && selected < currentDisplayedList.size()) {
                        openReceipt(currentDisplayedList.get(selected));
                    }
                }
            }
        });

        JScrollPane tableScroll = new JScrollPane(transactionTable);
        tableScroll.setBorder(BorderFactory.createLineBorder(UITheme.CARD_BORDER, 1));
        tableScroll.getViewport().setBackground(UITheme.CARD_BG);

        // 3. Bottom Action Bar
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setBackground(UITheme.BG_MAIN);
        bottomBar.setBorder(new EmptyBorder(12, 0, 0, 0));

        JLabel hintLabel = new JLabel("💡 Double-click any row to view and export the verified digital receipt");
        hintLabel.setFont(UITheme.FONT_SMALL);
        hintLabel.setForeground(UITheme.TEXT_MUTED);

        RoundedButton viewReceiptBtn = RoundedButton.createPrimary("View Selected Receipt");
        viewReceiptBtn.setPreferredSize(new Dimension(170, 36));
        viewReceiptBtn.addActionListener(e -> {
            int selected = transactionTable.getSelectedRow();
            if (selected != -1 && selected < currentDisplayedList.size()) {
                openReceipt(currentDisplayedList.get(selected));
            } else {
                JOptionPane.showMessageDialog(this, "Please select a transaction row from the table.", "No Selection", JOptionPane.INFORMATION_MESSAGE);
            }
        });

        bottomBar.add(hintLabel, BorderLayout.WEST);
        bottomBar.add(viewReceiptBtn, BorderLayout.EAST);

        add(topContainer, BorderLayout.NORTH);
        add(tableScroll, BorderLayout.CENTER);
        add(bottomBar, BorderLayout.SOUTH);

        refreshData();
    }

    public void refreshData() {
        applyFilters();
    }

    private void applyFilters() {
        User user = authService.getCurrentUser();
        if (user == null) return;

        List<Transaction> all = transactionService.getUserTransactions(user.getUserId());
        String query = searchField.getText().trim().toLowerCase();
        int typeIdx = typeFilterCombo.getSelectedIndex();
        int dateIdx = dateFilterCombo.getSelectedIndex();

        LocalDate now = LocalDate.now();

        List<Transaction> filtered = all.stream().filter(t -> {
            // Text Search
            if (!query.isEmpty()) {
                boolean matchesRef = t.getReferenceNumber().toLowerCase().contains(query);
                boolean matchesSender = t.getSenderName().toLowerCase().contains(query);
                boolean matchesReceiver = t.getReceiverName().toLowerCase().contains(query);
                boolean matchesNote = t.getNote().toLowerCase().contains(query);
                if (!matchesRef && !matchesSender && !matchesReceiver && !matchesNote) {
                    return false;
                }
            }

            // Type filter
            if (typeIdx == 1 && t.getType() != TransactionType.EXPENSE) return false;
            if (typeIdx == 2 && t.getType() != TransactionType.TRANSFER) return false;
            if (typeIdx == 3 && t.getType() != TransactionType.RECEIVED) return false;
            if (typeIdx == 4 && t.getType() != TransactionType.DEPOSIT) return false;

            // Date filter
            LocalDate txDate = t.getTimestamp().toLocalDate();
            if (dateIdx == 1 && !txDate.isEqual(now)) return false; // Today
            if (dateIdx == 2 && txDate.isBefore(now.minusDays(7))) return false; // Past 7 days
            if (dateIdx == 3 && !txDate.isAfter(now.withDayOfMonth(1).minusDays(1))) return false; // This month

            return true;
        }).collect(Collectors.toList());

        currentDisplayedList = filtered;
        totalTransactionsCountLabel.setText(filtered.size() + " Transactions Found");

        // Repopulate table
        tableModel.setRowCount(0);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");

        for (Transaction t : filtered) {
            boolean isCredit = Objects.equals(user.getUserId(), t.getReceiverUserId()) &&
                    (t.getType() == TransactionType.RECEIVED || t.getType() == TransactionType.DEPOSIT
                            || (t.getType() == TransactionType.TRANSFER && !Objects.equals(user.getUserId(), t.getSenderUserId())));

            String counterparty = isCredit ? ("From: " + t.getSenderName()) : ("To: " + t.getReceiverName());
            String sign = isCredit ? "+ ₹" : "- ₹";

            tableModel.addRow(new Object[]{
                    t.getReferenceNumber(),
                    t.getTimestamp().format(fmt),
                    counterparty + (t.getNote().isEmpty() ? "" : " (" + t.getNote() + ")"),
                    t.getCategory().getDisplayName(),
                    t.getType().name(),
                    t.getStatus(),
                    sign + t.getAmount().toPlainString()
            });
        }
    }

    private void openReceipt(Transaction t) {
        Receipt r = new Receipt(
                t.getReferenceNumber(), t.getTransactionId(), t.getSenderName(),
                t.getReceiverName(), t.getSenderUserId(), t.getReceiverUserId(),
                t.getAmount(), BigDecimal.ZERO, t.getCategory(), t.getNote(),
                t.getTimestamp(), "FinTrack Activity Record", t.getStatus()
        );
        new ReceiptDialog(SwingUtilities.getWindowAncestor(this), r).setVisible(true);
    }
}

