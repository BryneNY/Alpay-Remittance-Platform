package com.alpay.remittance.ui;

import com.alpay.remittance.dao.EnterpriseDAO;
import com.alpay.remittance.dao.OrganizationDAO;
import com.alpay.remittance.dao.TransferDAO;
import com.alpay.remittance.dao.UserAccountDAO;
import com.alpay.remittance.dao.WorkRequestDAO;
import com.alpay.remittance.model.enterprise.AlpayEnterprise;
import com.alpay.remittance.model.enterprise.Enterprise;
import com.alpay.remittance.model.organization.ComplianceRiskOrganization;
import com.alpay.remittance.model.organization.Organization;
import com.alpay.remittance.model.transfer.Transfer;
import com.alpay.remittance.model.transfer.TransferStatus;
import com.alpay.remittance.model.user.UserAccount;
import com.alpay.remittance.model.workqueue.PaymentInstruction;
import com.alpay.remittance.model.workqueue.TransferRequest;
import com.alpay.remittance.model.workqueue.WorkRequest;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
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
 * The MTO Officer's work area: verify each sender and payment, then approve the
 * transfer (sending a Payment Instruction to Alpay) or reject it.
 */
public class MTOOfficerWorkAreaPanel extends JPanel {

    private static final int GHANA_NETWORK_ID = 2;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final UserAccount account;
    private final WorkRequestDAO workRequestDAO = new WorkRequestDAO();
    private final TransferDAO transferDAO = new TransferDAO();
    private final UserAccountDAO userAccountDAO = new UserAccountDAO();

    private final DefaultTableModel queueModel = new DefaultTableModel(
            new String[] {"Request", "Reference", "Sender", "Beneficiary", "Amount (CAD)",
                          "Fee (CAD)", "Submitted", "Status"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable queueTable = new JTable(queueModel);
    private List<TransferRequest> requests = new ArrayList<>();

    public MTOOfficerWorkAreaPanel(UserAccount account) {
        this.account = account;
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 20, 20, 20));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Transfer requests", buildQueueTab());
                tabs.addTab("Reconciliation", new ReconciliationReportPanel(account));
        add(tabs, BorderLayout.CENTER);

        loadQueue();
    }

    // ================================================================ Queue tab

    private JPanel buildQueueTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));

        JPanel top = new JPanel(new BorderLayout());
        JLabel heading = new JLabel("Transfer requests from senders");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 18f));
        JLabel hint = new JLabel("Verify the sender and payment, then approve the transfer to send it to Alpay, or reject it.");
        hint.setForeground(Color.GRAY);
        top.add(heading, BorderLayout.NORTH);
        top.add(hint, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);

        queueTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        queueTable.setRowHeight(28);
        queueTable.getTableHeader().setReorderingAllowed(false);
        panel.add(new JScrollPane(queueTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Approve", this::approve));
        buttons.add(button("Reject", this::reject));
        buttons.add(button("Refresh", this::loadQueue));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** READ: the transfer requests in this officer's organization queue. */
    private void loadQueue() {
        Integer orgId = account.getOrganizationId();
        if (orgId == null) {
            showError("Your account is not linked to an organization.");
            return;
        }
        try {
            requests = new ArrayList<>();
            queueModel.setRowCount(0);
            for (WorkRequest request : workRequestDAO.readByOrganization(orgId)) {
                if (request instanceof TransferRequest tr) {
                    requests.add(tr);
                    Transfer t = tr.getTransfer();
                    queueModel.addRow(new Object[] {
                        "#" + tr.getRequestId(),
                        t.getReference(),
                        tr.getSender().getUsername(),
                        t.getBeneficiary().getFullName(),
                        String.format("%,.2f", t.getAmountCad()),
                        String.format("%,.2f", t.getFee()),
                        tr.getRequestDate().format(DATE_FORMAT),
                        readableStatus(tr.getStatus())
                    });
                }
            }
            TableStyler.fitColumns(queueTable);
        } catch (SQLException e) {
            showError("Could not load the queue.\n" + e.getMessage());
        }
    }

    /**
     * Approves the selected request after the three compliance checks are ticked.
     * Creates a Payment Instruction in Alpay's Compliance and Risk queue (between enterprises).
     */
    private void approve() {
        TransferRequest request = selectedPendingRequest();
        if (request == null) {
            return;
        }
        Transfer transfer = request.getTransfer();

        UserAccount sender;
        try {
            sender = userAccountDAO.read(request.getSender().getAccountId());
        } catch (SQLException e) {
            showError("Could not load the sender's details.\n" + e.getMessage());
            return;
        }

        JCheckBox kycCheck = new JCheckBox("Sender identity verified (KYC)");
        JCheckBox sanctionsCheck = new JCheckBox("Sanctions and AML screening clear");
        JCheckBox paymentCheck = new JCheckBox(String.format(
                "Payment of %,.2f CAD received (amount + fee)", transfer.getAmountCad() + transfer.getFee()));
        JTextArea notesArea = new JTextArea(3, 36);
        notesArea.setLineWrap(true);
        notesArea.setWrapStyleWord(true);

                JPanel checks = new JPanel();
        checks.setLayout(new javax.swing.BoxLayout(checks, javax.swing.BoxLayout.Y_AXIS));
        checks.add(new JLabel(String.format("<html><b>%s</b><br>Sender: %s (%s, %s)<br>Beneficiary: %s, %s<br>"
                + "Amount: %,.2f CAD → %,.2f GHS</html>",
                transfer.getReference(), sender.getPerson().getFullName(), sender.getPerson().getEmail(),
                sender.getPerson().getCountry(), transfer.getBeneficiary().getFullName(),
                transfer.getBeneficiary().getPayoutMethod(), transfer.getAmountCad(), transfer.getAmountGhs())));
        checks.add(kycCheck);
        checks.add(sanctionsCheck);
        checks.add(paymentCheck);
        checks.add(new JLabel("Notes (optional):"));

        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(checks, BorderLayout.NORTH);
        form.add(new JScrollPane(notesArea), BorderLayout.CENTER);

        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, "Approve transfer",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            if (!(kycCheck.isSelected() && sanctionsCheck.isSelected() && paymentCheck.isSelected())) {
                showError("All three checks must be completed before the transfer can be approved.");
            } else if (notesArea.getText().trim().length() > InputValidator.NOTE_MAX) {
                showError(InputValidator.tooLong("Notes", InputValidator.NOTE_MAX));
            } else {
                break;
            }
        }

        String notes = notesArea.getText().trim();
        try {
            // 1. Send the Payment Instruction across to Alpay first, so nothing changes if this fails
            PaymentInstruction instruction = new PaymentInstruction();
            instruction.setTransfer(transfer);
            instruction.setSender(account);
            instruction.setOrganizationId(alpayComplianceRiskId());
            instruction.setMessage(String.format("MTO approved %s: %,.2f CAD to %s. Please screen.",
                    transfer.getReference(), transfer.getAmountCad(), transfer.getBeneficiary().getFullName()));
            workRequestDAO.create(instruction);

            // 2. Close the Transfer Request as approved
            request.setReceiver(account);
            request.setStatus("APPROVED");
            request.setVerificationNotes(notes.isEmpty() ? "KYC, sanctions and payment checks passed" : notes);
            request.setResolveDate(LocalDateTime.now());
            workRequestDAO.update(request);

            // 3. Move the transfer to its next status
            transferDAO.updateStatus(transfer.getTransferId(), TransferStatus.MTO_APPROVED);

            showInfo(transfer.getReference() + " approved.\n\n"
                   + "A Payment Instruction has been sent to Alpay Compliance and Risk for screening.");
            loadQueue();
        } catch (SQLException e) {
            showError("The transfer could not be approved.\n" + e.getMessage());
        }
    }

    /** Rejects the selected request. A reason is required, for the audit trail. */
    private void reject() {
        TransferRequest request = selectedPendingRequest();
        if (request == null) {
            return;
        }
        Transfer transfer = request.getTransfer();

        JTextArea reasonArea = new JTextArea(4, 36);
        reasonArea.setLineWrap(true);
        reasonArea.setWrapStyleWord(true);
        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(new JLabel("Reason for rejecting " + transfer.getReference() + ":"), BorderLayout.NORTH);
        form.add(new JScrollPane(reasonArea), BorderLayout.CENTER);

        String reason;
        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, "Reject transfer",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            reason = reasonArea.getText().trim();
            if (!reason.isEmpty() && reason.length() <= 500) {
                break;
            }
            showError("Enter a reason of up to 500 characters.");
        }

        try {
            request.setReceiver(account);
            request.setStatus("REJECTED");
            request.setVerificationNotes(reason);
            request.setResolveDate(LocalDateTime.now());
            workRequestDAO.update(request);
            transferDAO.updateStatus(transfer.getTransferId(), TransferStatus.REJECTED);
            showInfo(transfer.getReference() + " has been rejected.");
            loadQueue();
        } catch (SQLException e) {
            showError("The transfer could not be rejected.\n" + e.getMessage());
        }
    }

    private TransferRequest selectedPendingRequest() {
        int row = queueTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select a transfer request in the table first.");
            return null;
        }
        TransferRequest request = requests.get(row);
        if (!"PENDING".equals(request.getStatus())) {
            showInfo("This request has already been " + request.getStatus().toLowerCase() + ".");
            return null;
        }
        return request;
    }

    /** Finds Alpay's Compliance and Risk organization, which screens payment instructions. */
    private int alpayComplianceRiskId() throws SQLException {
        for (Enterprise enterprise : new EnterpriseDAO(GHANA_NETWORK_ID).readAll()) {
            if (enterprise instanceof AlpayEnterprise) {
                for (Organization org : new OrganizationDAO(enterprise.getEnterpriseId()).readAll()) {
                    if (org instanceof ComplianceRiskOrganization) {
                        return org.getOrganizationId();
                    }
                }
            }
        }
        throw new SQLException("Alpay's Compliance and Risk organization was not found.");
    }

    // ================================================================ helpers

    private String readableStatus(String status) {
        return switch (status) {
            case "PENDING" -> "Waiting for review";
            case "APPROVED" -> "Approved";
            case "REJECTED" -> "Rejected";
            default -> status;
        };
    }

    private JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(e -> action.run());
        return button;
    }

    private JPanel placeholder(String text) {
        JPanel panel = new JPanel();
        panel.add(new JLabel(text));
        return panel;
    }

    private void showInfo(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.ERROR_MESSAGE);
    }
}