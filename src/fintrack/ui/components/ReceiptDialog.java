package fintrack.ui.components;

import fintrack.model.Receipt;
import fintrack.ui.UITheme;
import fintrack.util.QRCodeUtil;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.time.format.DateTimeFormatter;

/**
 * Modern digital receipt dialog for completed transactions.
 */
public class ReceiptDialog extends JDialog {

    public ReceiptDialog(Window parent, Receipt receipt) {
        super(parent, "Payment Receipt", ModalityType.APPLICATION_MODAL);
        initUI(receipt);
    }

    private void initUI(Receipt receipt) {
        setSize(460, 620);
        setResizable(false);
        setLocationRelativeTo(getParent());
        getContentPane().setBackground(UITheme.CARD_BG);
        setLayout(new BorderLayout());

        JPanel container = new JPanel();
        container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));
        container.setBackground(UITheme.CARD_BG);
        container.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));

        // Header: Success Icon & Badge
        JLabel successBadge = new JLabel("✓ Payment Successful");
        successBadge.setFont(UITheme.FONT_SUBTITLE);
        successBadge.setForeground(UITheme.SUCCESS_EMERALD);
        successBadge.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel amountLabel = new JLabel("₹ " + receipt.getAmount().toPlainString());
        amountLabel.setFont(UITheme.FONT_AMOUNT_LARGE);
        amountLabel.setForeground(UITheme.TEXT_PRIMARY);
        amountLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel timeLabel = new JLabel(receipt.getTimestamp().format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a")));
        timeLabel.setFont(UITheme.FONT_SMALL);
        timeLabel.setForeground(UITheme.TEXT_SECONDARY);
        timeLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Receipt Details Box
        RoundedCard detailsCard = new RoundedCard(14, new Color(248, 250, 252));
        detailsCard.setLayout(new GridLayout(6, 2, 8, 10));
        detailsCard.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        detailsCard.setAlignmentX(Component.CENTER_ALIGNMENT);
        detailsCard.setMaximumSize(new Dimension(380, 200));

        addDetailRow(detailsCard, "Reference No:", receipt.getReferenceNumber());
        addDetailRow(detailsCard, "To Recipient:", receipt.getReceiverName());
        addDetailRow(detailsCard, "Payment ID:", receipt.getReceiverPaymentId());
        addDetailRow(detailsCard, "Category:", receipt.getCategory().getDisplayName());
        addDetailRow(detailsCard, "Payment Note:", receipt.getNote().isEmpty() ? "Payment" : receipt.getNote());
        addDetailRow(detailsCard, "Payment Status:", receipt.getStatus());

        // Receipt Verification QR Code Stamp
        BufferedImage qrImg = QRCodeUtil.generateQRCodeImage(receipt.getReferenceNumber(), 90);
        JLabel qrLabel = new JLabel(new ImageIcon(qrImg));
        qrLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel stampText = new JLabel("FinTrack Digitally Verified");
        stampText.setFont(UITheme.FONT_SMALL_BOLD);
        stampText.setForeground(UITheme.TEXT_SECONDARY);
        stampText.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Buttons
        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        btnPanel.setBackground(UITheme.CARD_BG);
        btnPanel.setAlignmentX(Component.CENTER_ALIGNMENT);

        RoundedButton copyBtn = RoundedButton.createSecondary("Copy Ref ID");
        copyBtn.setPreferredSize(new Dimension(120, 38));
        copyBtn.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                    new StringSelection(receipt.getReferenceNumber()), null);
            copyBtn.setText("Copied!");
        });

        RoundedButton closeBtn = RoundedButton.createPrimary("Done");
        closeBtn.setPreferredSize(new Dimension(100, 38));
        closeBtn.addActionListener(e -> dispose());

        btnPanel.add(copyBtn);
        btnPanel.add(closeBtn);

        // Assemble
        container.add(successBadge);
        container.add(Box.createVerticalStrut(8));
        container.add(amountLabel);
        container.add(Box.createVerticalStrut(4));
        container.add(timeLabel);
        container.add(Box.createVerticalStrut(18));
        container.add(detailsCard);
        container.add(Box.createVerticalStrut(16));
        container.add(qrLabel);
        container.add(Box.createVerticalStrut(4));
        container.add(stampText);
        container.add(Box.createVerticalStrut(20));
        container.add(btnPanel);

        add(container, BorderLayout.CENTER);
    }

    private void addDetailRow(JPanel panel, String label, String value) {
        JLabel l = new JLabel(label);
        l.setFont(UITheme.FONT_SMALL_BOLD);
        l.setForeground(UITheme.TEXT_SECONDARY);

        JLabel v = new JLabel(value);
        v.setFont(UITheme.FONT_SMALL);
        v.setForeground(UITheme.TEXT_PRIMARY);

        panel.add(l);
        panel.add(v);
    }
}

