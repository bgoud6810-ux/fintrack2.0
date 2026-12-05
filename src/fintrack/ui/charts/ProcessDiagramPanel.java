package fintrack.ui.charts;

import fintrack.ui.UITheme;

import javax.swing.*;
import java.awt.*;

/**
 * Section 5.D Interactive Process Diagram Component.
 * Paints live architectural flows: Payment Flow, Spending Awareness Flow, and System Architecture.
 */
public class ProcessDiagramPanel extends JPanel {

    public enum DiagramType {
        PAYMENT_FLOW("Payment Execution Flow"),
        SPENDING_AWARENESS("Spending Awareness Flow"),
        ARCHITECTURE("FinTrack Architecture");

        private final String title;

        DiagramType(String title) {
            this.title = title;
        }

        public String getTitle() {
            return title;
        }
    }

    private DiagramType currentDiagram = DiagramType.PAYMENT_FLOW;

    public ProcessDiagramPanel() {
        setOpaque(false);
    }

    public void setDiagramType(DiagramType type) {
        this.currentDiagram = type;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        UITheme.applyAntiAliasing(g);
        Graphics2D g2 = (Graphics2D) g;

        int width = getWidth();
        int height = getHeight();

        // Diagram Title
        g2.setFont(UITheme.FONT_SECTION);
        g2.setColor(UITheme.TEXT_PRIMARY);
        g2.drawString(currentDiagram.getTitle(), 16, 24);

        if (currentDiagram == DiagramType.PAYMENT_FLOW) {
            drawPaymentFlow(g2, width, height);
        } else if (currentDiagram == DiagramType.SPENDING_AWARENESS) {
            drawSpendingAwarenessFlow(g2, width, height);
        } else {
            drawArchitectureFlow(g2, width, height);
        }
    }

    private void drawPaymentFlow(Graphics2D g2, int width, int height) {
        String[] steps = {
                "1. Recipient Lookup",
                "2. Enter Amount",
                "3. Password Verification",
                "4. Balance Deduction",
                "5. Crediting Receiver",
                "6. Digital Receipt"
        };
        Color[] colors = {
                new Color(37, 99, 235),
                new Color(124, 58, 237),
                new Color(245, 158, 11),
                new Color(239, 68, 68),
                new Color(16, 185, 129),
                new Color(13, 148, 136)
        };

        drawHorizontalPipeline(g2, steps, colors, width, height);
    }

    private void drawSpendingAwarenessFlow(Graphics2D g2, int width, int height) {
        String[] steps = {
                "1. Transaction Occurs",
                "2. Expense Classification",
                "3. Consumption Calculation",
                "4. Limit Evaluation (50/80/100%)",
                "5. Alert Generation",
                "6. Insights Dashboard"
        };
        Color[] colors = {
                new Color(15, 23, 42),
                new Color(124, 58, 237),
                new Color(6, 182, 212),
                new Color(245, 158, 11),
                new Color(239, 68, 68),
                new Color(16, 185, 129)
        };

        drawHorizontalPipeline(g2, steps, colors, width, height);
    }

    private void drawArchitectureFlow(Graphics2D g2, int width, int height) {
        String[] steps = {
                "GUI Layer (Swing)",
                "Security Layer (Section 15)",
                "Service Layer (Business)",
                "DAO Layer (Data Access)",
                "Storage (In-Memory / MySQL)"
        };
        Color[] colors = {
                new Color(37, 99, 235),
                new Color(245, 158, 11),
                new Color(124, 58, 237),
                new Color(13, 148, 136),
                new Color(15, 23, 42)
        };

        drawHorizontalPipeline(g2, steps, colors, width, height);
    }

    private void drawHorizontalPipeline(Graphics2D g2, String[] steps, Color[] colors, int width, int height) {
        int n = steps.length;
        int padX = 20;
        int availWidth = width - (2 * padX);
        int nodeWidth = (availWidth / n) - 16;
        int nodeHeight = 50;
        int nodeY = (height - nodeHeight) / 2 + 8;

        for (int i = 0; i < n; i++) {
            int x = padX + i * (nodeWidth + 16);

            // Node box
            g2.setColor(new Color(colors[i].getRed(), colors[i].getGreen(), colors[i].getBlue(), 28));
            g2.fillRoundRect(x, nodeY, nodeWidth, nodeHeight, 12, 12);

            g2.setColor(colors[i]);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRoundRect(x, nodeY, nodeWidth, nodeHeight, 12, 12);

            // Node text
            g2.setColor(UITheme.TEXT_PRIMARY);
            g2.setFont(UITheme.FONT_SMALL_BOLD);
            String text = steps[i];

            // Word wrap inside node if needed
            FontMetrics fm = g2.getFontMetrics();
            if (fm.stringWidth(text) > nodeWidth - 6) {
                String[] parts = text.split(" ", 2);
                int w1 = fm.stringWidth(parts[0]);
                g2.drawString(parts[0], x + (nodeWidth - w1) / 2, nodeY + 20);
                if (parts.length > 1) {
                    int w2 = fm.stringWidth(parts[1]);
                    g2.drawString(parts[1], x + (nodeWidth - w2) / 2, nodeY + 36);
                }
            } else {
                int tw = fm.stringWidth(text);
                g2.drawString(text, x + (nodeWidth - tw) / 2, nodeY + 29);
            }

            // Arrow to next node
            if (i < n - 1) {
                int arrowStartX = x + nodeWidth + 3;
                int arrowEndX = arrowStartX + 10;
                int arrowY = nodeY + (nodeHeight / 2);

                g2.setColor(UITheme.TEXT_MUTED);
                g2.setStroke(new BasicStroke(1.8f));
                g2.drawLine(arrowStartX, arrowY, arrowEndX, arrowY);
                // Arrowhead
                g2.drawLine(arrowEndX, arrowY, arrowEndX - 3, arrowY - 3);
                g2.drawLine(arrowEndX, arrowY, arrowEndX - 3, arrowY + 3);
            }
        }
    }
}

