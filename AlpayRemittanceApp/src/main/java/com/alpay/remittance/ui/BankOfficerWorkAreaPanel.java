package com.alpay.remittance.ui;

import com.alpay.remittance.dao.TransferDAO;
import com.alpay.remittance.dao.WorkRequestDAO;
import com.alpay.remittance.model.transfer.Beneficiary;
import com.alpay.remittance.model.transfer.PayoutMethod;
import com.alpay.remittance.model.transfer.Transfer;
import com.alpay.remittance.model.transfer.TransferStatus;
import com.alpay.remittance.model.user.UserAccount;
import com.alpay.remittance.model.workqueue.SettlementRequest;
import com.alpay.remittance.model.workqueue.WorkRequest;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import javax.swing.BoxLayout;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;

/**
 * The Partner Bank Officer's work area: settle funds from Alpay's settlement requests,
 * converting them to cedis, and pay beneficiaries who receive money in a bank account.
 */
public class BankOfficerWorkAreaPanel extends JPanel {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final UserAccount account;
    private final WorkRequestDAO workRequestDAO = new WorkRequestDAO();
    private final TransferDAO transferDAO = new TransferDAO();

    // Settlement requests tab
    private final DefaultTableModel settlementModel = readOnlyModel(
            "Request", "Reference", "From Alpay officer", "Beneficiary", "Payout method",
            "Amount (CAD)", "Rate", "Amount (GHS)", "Received", "Status");
    private final JTable settlementTable = new JTable(settlementModel);
    private List<SettlementRequest> settlements = new ArrayList<>();

    // Bank payouts tab
    private final DefaultTableModel payoutModel = readOnlyModel(
            "Reference", "Beneficiary", "Bank", "Account number", "Amount (GHS)", "Status");
    private final JTable payoutTable = new JTable(payoutModel);
    private List<Transfer> bankPayouts = new ArrayList<>();

    public BankOfficerWorkAreaPanel(UserAccount account) {
        this.account = account;
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 20, 20, 20));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Settlement requests", buildSettlementTab());
        tabs.addTab("Bank payouts", buildPayoutTab());
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedIndex() == 1) {
                loadBankPayouts();
            }
        });
        add(tabs, BorderLayout.CENTER);

        loadSettlements();
    }

    // ================================================================ Settlement requests tab

    private JPanel buildSettlementTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("Settlement requests from Alpay",
                "Confirm the funds arrived in the nostro account and convert them to cedis at the approved rate."),
                BorderLayout.NORTH);

        styleTable(settlementTable);
        panel.add(new JScrollPane(settlementTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Settle", this::settle));
        buttons.add(button("Reject", this::reject));
        buttons.add(button("Refresh", this::loadSettlements));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** READ: the settlement requests in the bank's Settlement and Payouts queue. */
    private void loadSettlements() {
        Integer orgId = account.getOrganizationId();
        if (orgId == null) {
            showError("Your account is not linked to an organization.");
            return;
        }
        try {
            settlements = new ArrayList<>();
            settlementModel.setRowCount(0);
            for (WorkRequest request : workRequestDAO.readByOrganization(orgId)) {
                if (request instanceof SettlementRequest sr) {
                    settlements.add(sr);
                    Transfer t = sr.getTransfer();
                    settlementModel.addRow(new Object[] {
                        "#" + sr.getRequestId(),
                        t.getReference(),
                        sr.getSender().getUsername(),
                        t.getBeneficiary().getFullName(),
                        t.getBeneficiary().getPayoutMethod(),
                        String.format("%,.2f", t.getAmountCad()),
                        String.format("%.4f", t.getExchangeRate()),
                        String.format("%,.2f", t.getAmountGhs()),
                        sr.getRequestDate().format(DATE_FORMAT),
                        readableStatus(sr.getStatus())
                    });
                }
            }
            TableStyler.fitColumns(settlementTable);
        } catch (SQLException e) {
            showError("Could not load the settlement requests.\n" + e.getMessage());
        }
    }

    /** Settles the selected request: records the cedi amount and marks the transfer Settled. */
    private void settle() {
        SettlementRequest request = selectedPendingSettlement();
        if (request == null) {
            return;
        }
        Transfer transfer = request.getTransfer();
        boolean momo = transfer.getBeneficiary().getPayoutMethod() == PayoutMethod.MOMO_WALLET;

        JCheckBox fundsCheck = new JCheckBox(String.format(
                "%,.2f CAD received in the nostro account", transfer.getAmountCad()));
        JCheckBox rateCheck = new JCheckBox(String.format(
                "Converted at the approved rate of %.4f GHS per CAD", transfer.getExchangeRate()));

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel(String.format("<html><b>%s</b><br>Beneficiary: %s (%s)<br>"
                + "Settled amount: <b>%,.2f GHS</b><br>Next step: %s</html>",
                transfer.getReference(), transfer.getBeneficiary().getFullName(),
                transfer.getBeneficiary().getPayoutMethod(), transfer.getAmountGhs(),
                momo ? "Alpay credits the MoMo wallet" : "the bank credits the account (Bank payouts tab)")));
        form.add(Box.createVerticalStrut(12));
        form.add(fundsCheck);
        form.add(Box.createVerticalStrut(4));
        form.add(rateCheck);

        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, "Settle transfer",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            if (fundsCheck.isSelected() && rateCheck.isSelected()) {
                break;
            }
            showError("Both checks must be completed before settling.");
        }

        try {
            request.setReceiver(account);
            request.setSettledAmountGhs(transfer.getAmountGhs());
            request.setStatus("RESOLVED");
            request.setResolveDate(LocalDateTime.now());
            workRequestDAO.update(request);
            transferDAO.updateStatus(transfer.getTransferId(), TransferStatus.SETTLED);

            showInfo(String.format("%s settled: %,.2f GHS.%n%n%s", transfer.getReference(),
                    transfer.getAmountGhs(),
                    momo ? "It is now in Alpay's MoMo payouts queue for wallet crediting."
                         : "Credit the beneficiary's account on the Bank payouts tab."));
            loadSettlements();
        } catch (SQLException e) {
            showError("The transfer could not be settled.\n" + e.getMessage());
        }
    }

    /** Rejects the selected request, for example if the funds never arrived. */
    private void reject() {
        SettlementRequest request = selectedPendingSettlement();
        if (request == null) {
            return;
        }
        Transfer transfer = request.getTransfer();

        JTextArea reasonArea = new JTextArea(4, 36);
        reasonArea.setLineWrap(true);
        reasonArea.setWrapStyleWord(true);
        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(new JLabel("Reason for rejecting the settlement of " + transfer.getReference() + ":"),
                BorderLayout.NORTH);
        form.add(new JScrollPane(reasonArea), BorderLayout.CENTER);

        String reason;
        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, "Reject settlement",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            reason = reasonArea.getText().trim();
            int maxReason = InputValidator.NOTE_MAX - (request.getMessage() + " | Rejected: ").length();
            if (!reason.isEmpty() && reason.length() <= maxReason) {
                break;
            }
            showError("Enter a reason of up to " + maxReason + " characters.");
        }

        try {
            request.setReceiver(account);
            request.setStatus("REJECTED");
            request.setMessage(request.getMessage() + " | Rejected: " + reason);
            request.setResolveDate(LocalDateTime.now());
            workRequestDAO.update(request);
            transferDAO.updateStatus(transfer.getTransferId(), TransferStatus.REJECTED);
            showInfo("The settlement of " + transfer.getReference() + " has been rejected.");
            loadSettlements();
        } catch (SQLException e) {
            showError("The settlement could not be rejected.\n" + e.getMessage());
        }
    }

    private SettlementRequest selectedPendingSettlement() {
        int row = settlementTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select a settlement request in the table first.");
            return null;
        }
        SettlementRequest request = settlements.get(row);
        if (!"PENDING".equals(request.getStatus())) {
            showInfo("This settlement request has already been processed.");
            return null;
        }
        return request;
    }

    // ================================================================ Bank payouts tab

    private JPanel buildPayoutTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("Bank payouts",
                "Settled transfers waiting for the bank to credit the beneficiary's bank account."),
                BorderLayout.NORTH);

        styleTable(payoutTable);
        panel.add(new JScrollPane(payoutTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Credit account", this::creditAccount));
        buttons.add(button("Refresh", this::loadBankPayouts));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** READ: settled transfers whose beneficiary is paid into a bank account. */
    private void loadBankPayouts() {
        try {
            bankPayouts = new ArrayList<>();
            payoutModel.setRowCount(0);
            for (Transfer t : transferDAO.readAll()) {
                Beneficiary b = t.getBeneficiary();
                if (t.getStatus() == TransferStatus.SETTLED && b.getPayoutMethod() == PayoutMethod.BANK_ACCOUNT) {
                    bankPayouts.add(t);
                    payoutModel.addRow(new Object[] {
                        t.getReference(),
                        b.getFullName(),
                        b.getBankName(),
                        b.getAccountNumber(),
                        String.format("%,.2f", t.getAmountGhs()),
                        t.getStatus()
                    });
                }
            }
            TableStyler.fitColumns(settlementTable);
        } catch (SQLException e) {
            showError("Could not load bank payouts.\n" + e.getMessage());
        }
    }

    /** Credits the beneficiary's bank account and marks the transfer Paid. */
    private void creditAccount() {
        int row = payoutTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select a settled transfer in the table first.");
            return;
        }
        Transfer transfer = bankPayouts.get(row);
        Beneficiary b = transfer.getBeneficiary();
        int answer = JOptionPane.showConfirmDialog(this,
                String.format("Credit %,.2f GHS to %s's account %s at %s?",
                        transfer.getAmountGhs(), b.getFullName(), b.getAccountNumber(), b.getBankName()),
                "Credit bank account", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            transferDAO.updateStatus(transfer.getTransferId(), TransferStatus.PAID);
            showInfo(transfer.getReference() + " paid. The beneficiary's account has been credited.");
            loadBankPayouts();
        } catch (SQLException e) {
            showError("The account could not be credited.\n" + e.getMessage());
        }
    }

    // ================================================================ helpers

    private String readableStatus(String status) {
        return switch (status) {
            case "PENDING" -> "Waiting for settlement";
            case "RESOLVED" -> "Settled";
            case "REJECTED" -> "Rejected";
            default -> status;
        };
    }

    private static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private void styleTable(JTable table) {
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(28);
        table.getTableHeader().setReorderingAllowed(false);
    }

    private JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(e -> action.run());
        return button;
    }

    private JPanel heading(String title, String hintText) {
        JPanel top = new JPanel(new BorderLayout());
        JLabel heading = new JLabel(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 18f));
        JLabel hint = new JLabel(hintText);
        hint.setForeground(Color.GRAY);
        top.add(heading, BorderLayout.NORTH);
        top.add(hint, BorderLayout.SOUTH);
        return top;
    }

    private void showInfo(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.ERROR_MESSAGE);
    }
}