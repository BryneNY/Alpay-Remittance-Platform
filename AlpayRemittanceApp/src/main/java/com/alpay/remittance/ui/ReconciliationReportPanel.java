package com.alpay.remittance.ui;

import com.alpay.remittance.dao.TransferDAO;
import com.alpay.remittance.model.transfer.ReconciliationReport;
import com.alpay.remittance.model.transfer.Transfer;
import com.alpay.remittance.model.transfer.TransferStatus;
import com.alpay.remittance.model.user.UserAccount;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Reconciliation report shared by the MTO Officer and the Alpay Compliance Officer.
 * Flags paid transfers whose amounts don't match, and transfers stuck at one stage,
 * and lets the officer mark matching paid transfers as reconciled.
 */
public class ReconciliationReportPanel extends JPanel {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Color RED = new Color(0xC0392B);
    private static final Color AMBER = new Color(0xB9770E);
    private static final Color GREEN = new Color(0x1E8449);

    private final UserAccount account;
    private final TransferDAO transferDAO = new TransferDAO();

    private final JTextField fromField = new JTextField(LocalDate.now().minusDays(30).toString(), 10);
    private final JTextField toField = new JTextField(LocalDate.now().toString(), 10);
    private final JSpinner stuckDaysSpinner = new JSpinner(new SpinnerNumberModel(2, 0, 90, 1));

    private final JLabel countValue = statValue();
    private final JLabel sentValue = statValue();
    private final JLabel paidOutValue = statValue();
    private final JLabel mismatchValue = statValue();
    private final JLabel stuckValue = statValue();
    private final JLabel readyValue = statValue();

    private final DefaultTableModel model = new DefaultTableModel(new String[] {
        "Reference", "Created", "Sender", "Beneficiary", "Sent (CAD)", "Rate",
        "Paid out (GHS)", "Expected (GHS)", "Status", "Check"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);

    private ReconciliationReport report;
    private List<Transfer> rows = new ArrayList<>();
    private Set<Transfer> mismatches = new HashSet<>();
    private Set<Transfer> stuck = new HashSet<>();

    public ReconciliationReportPanel(UserAccount account) {
        this.account = account;
        setLayout(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));

        // Heading and filters
        JPanel top = new JPanel(new BorderLayout(0, 10));
        JPanel titles = new JPanel(new BorderLayout());
        JLabel heading = new JLabel("Reconciliation report");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 18f));
        JLabel hint = new JLabel("Check that every paid transfer matches the amount sent, find transfers stuck at one stage, "
                + "and confirm paid transfers as reconciled.");
        hint.setForeground(Color.GRAY);
        titles.add(heading, BorderLayout.NORTH);
        titles.add(hint, BorderLayout.SOUTH);
        top.add(titles, BorderLayout.NORTH);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.add(new JLabel("From"));
        filters.add(fromField);
        filters.add(new JLabel("To"));
        filters.add(toField);
        filters.add(new JLabel("   Stuck after (days)"));
        filters.add(stuckDaysSpinner);
        filters.add(button("Generate report", this::generate));
        top.add(filters, BorderLayout.CENTER);

        // Summary cards
        JPanel stats = new JPanel(new GridLayout(1, 6, 10, 0));
        stats.add(statCard("Transfers", countValue));
        stats.add(statCard("Sent", sentValue));
        stats.add(statCard("Paid out", paidOutValue));
        stats.add(statCard("Mismatches", mismatchValue));
        stats.add(statCard("Stuck", stuckValue));
        stats.add(statCard("Ready to reconcile", readyValue));
        top.add(stats, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        // Results table, with the Check column colour-coded
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(28);
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(9).setCellRenderer(new CheckRenderer());
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Mark as reconciled", this::markReconciled));
        add(buttons, BorderLayout.SOUTH);

        generate();
    }

    /** Builds the report for the chosen dates using the ReconciliationReport model class. */
    private void generate() {
        LocalDate from;
        LocalDate to;
        try {
            from = LocalDate.parse(fromField.getText().trim());
            to = LocalDate.parse(toField.getText().trim());
        } catch (DateTimeParseException e) {
            showError("Enter dates in the format YYYY-MM-DD, for example 2026-11-30.");
            return;
        }
        if (from.isAfter(to)) {
            showError("The From date must be on or before the To date.");
            return;
        }

        try {
            report = new ReconciliationReport(transferDAO.readAll());
            report.generate(from, to);
            rows = report.getTransfers();
            mismatches = new HashSet<>(report.findMismatches());
            stuck = new HashSet<>(report.findStuckTransfers((Integer) stuckDaysSpinner.getValue()));

            double sent = 0;
            double paidOut = 0;
            int ready = 0;
            model.setRowCount(0);
            for (Transfer t : rows) {
                boolean paid = t.getStatus() == TransferStatus.PAID || t.getStatus() == TransferStatus.RECONCILED;
                if (t.getStatus() != TransferStatus.REJECTED) {
                    sent += t.getAmountCad();
                }
                if (paid) {
                    paidOut += t.getAmountGhs();
                }
                String check = checkFor(t);
                if ("Ready to reconcile".equals(check)) {
                    ready++;
                }
                model.addRow(new Object[] {
                    t.getReference(),
                    t.getCreatedAt().format(DATE_FORMAT),
                    t.getSender().getUsername(),
                    t.getBeneficiary().getFullName(),
                    String.format("%,.2f", t.getAmountCad()),
                    String.format("%.4f", t.getExchangeRate()),
                    paid ? String.format("%,.2f", t.getAmountGhs()) : "-",
                    String.format("%,.2f", expectedGhs(t)),
                    t.getStatus(),
                    check
                });
            }

            countValue.setText(String.valueOf(rows.size()));
            sentValue.setText(String.format("%,.2f CAD", sent));
            paidOutValue.setText(String.format("%,.2f GHS", paidOut));
            mismatchValue.setText(String.valueOf(mismatches.size()));
            stuckValue.setText(String.valueOf(stuck.size()));
            readyValue.setText(String.valueOf(ready));
            mismatchValue.setForeground(mismatches.isEmpty() ? Color.DARK_GRAY : RED);
            stuckValue.setForeground(stuck.isEmpty() ? Color.DARK_GRAY : AMBER);
            TableStyler.fitColumns(table);
        } catch (SQLException e) {
            showError("Could not generate the report.\n" + e.getMessage());
        }
    }

    /** The result shown in the Check column for one transfer. */
    private String checkFor(Transfer t) {
        if (mismatches.contains(t)) {
            return "Mismatch";
        }
        if (stuck.contains(t)) {
            return "Stuck";
        }
        return switch (t.getStatus()) {
            case PAID -> "Ready to reconcile";
            case RECONCILED -> "Reconciled";
            case REJECTED -> "Rejected";
            default -> "In progress";
        };
    }

    /** Confirms a paid, matching transfer as reconciled, recording who did it and when. */
    private void markReconciled() {
        int row = table.getSelectedRow();
        if (row < 0) {
            showInfo("Select a transfer in the table first.");
            return;
        }
        Transfer transfer = rows.get(row);
        if (mismatches.contains(transfer)) {
            showError(transfer.getReference() + " has a mismatch and can't be reconciled.\n"
                    + "Investigate the difference with the payout partner first.");
            return;
        }
        if (transfer.getStatus() != TransferStatus.PAID) {
            showInfo("Only paid transfers can be reconciled. This one is " + transfer.getStatus() + ".");
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this, String.format(
                "Confirm %s as reconciled?%n%nSent: %,.2f CAD at %.4f%nPaid out: %,.2f GHS (expected %,.2f GHS)",
                transfer.getReference(), transfer.getAmountCad(), transfer.getExchangeRate(),
                transfer.getAmountGhs(), expectedGhs(transfer)),
                "Mark as reconciled", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            report.markReconciled(transfer);   // enforces the "paid only" rule in the model
            transferDAO.markReconciled(transfer.getTransferId(), account.getAccountId());
            showInfo(transfer.getReference() + " has been reconciled.");
            generate();
        } catch (IllegalStateException | SQLException e) {
            showError("The transfer could not be reconciled.\n" + e.getMessage());
        }
    }

    private double expectedGhs(Transfer t) {
        return Math.round(t.getAmountCad() * t.getExchangeRate() * 100.0) / 100.0;
    }

    /** Colours the Check column: red for mismatches, amber for stuck, green for reconciled. */
    private static class CheckRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (!isSelected) {
                String text = String.valueOf(value);
                c.setForeground(switch (text) {
                    case "Mismatch" -> RED;
                    case "Stuck" -> AMBER;
                    case "Reconciled" -> GREEN;
                    default -> Color.DARK_GRAY;
                });
            }
            setFont(getFont().deriveFont(Font.BOLD));
            return c;
        }
    }

    // ================================================================ helpers

    private JPanel statCard(String label, JLabel value) {
        JPanel card = new JPanel(new BorderLayout(0, 4));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xD5DCE4)),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));
        JLabel name = new JLabel(label);
        name.setForeground(Color.GRAY);
        card.add(name, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    private static JLabel statValue() {
        JLabel label = new JLabel("-");
        label.setFont(label.getFont().deriveFont(Font.BOLD, 18f));
        return label;
    }

    private JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(e -> action.run());
        return button;
    }

    private void showInfo(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.ERROR_MESSAGE);
    }
}