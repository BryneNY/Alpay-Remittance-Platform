package com.alpay.remittance.ui;

import com.alpay.remittance.dao.EnterpriseDAO;
import com.alpay.remittance.dao.OrganizationDAO;
import com.alpay.remittance.dao.TransferDAO;
import com.alpay.remittance.dao.WorkRequestDAO;
import com.alpay.remittance.model.enterprise.Enterprise;
import com.alpay.remittance.model.enterprise.PartnerBankEnterprise;
import com.alpay.remittance.model.organization.Organization;
import com.alpay.remittance.model.organization.SettlementPayoutsOrganization;
import com.alpay.remittance.model.transfer.Beneficiary;
import com.alpay.remittance.model.transfer.PayoutMethod;
import com.alpay.remittance.model.transfer.Transfer;
import com.alpay.remittance.model.transfer.TransferStatus;
import com.alpay.remittance.model.user.UserAccount;
import com.alpay.remittance.model.workqueue.PaymentInstruction;
import com.alpay.remittance.model.workqueue.SettlementRequest;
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
 * The Alpay Compliance Officer's work area: screen payment instructions from the MTO,
 * send settlement requests to the Partner Bank, and credit MoMo wallets once funds are settled.
 */
public class ComplianceOfficerWorkAreaPanel extends JPanel {

    private static final int GHANA_NETWORK_ID = 2;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final UserAccount account;
    private final WorkRequestDAO workRequestDAO = new WorkRequestDAO();
    private final TransferDAO transferDAO = new TransferDAO();

    // Payment instructions tab
    private final DefaultTableModel instructionModel = readOnlyModel(
            "Request", "Reference", "From MTO officer", "Beneficiary", "Payout method",
            "Amount (GHS)", "Received", "Status");
    private final JTable instructionTable = new JTable(instructionModel);
    private List<PaymentInstruction> instructions = new ArrayList<>();

    // MoMo payouts tab
    private final DefaultTableModel momoModel = readOnlyModel(
            "Reference", "Beneficiary", "Wallet number", "Amount (GHS)", "Status");
    private final JTable momoTable = new JTable(momoModel);
    private List<Transfer> momoTransfers = new ArrayList<>();

    public ComplianceOfficerWorkAreaPanel(UserAccount account) {
        this.account = account;
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 20, 20, 20));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Payment instructions", buildInstructionsTab());
        tabs.addTab("MoMo payouts", buildMomoTab());
                tabs.addTab("Reconciliation", new ReconciliationReportPanel(account));
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedIndex() == 1) {
                loadMomoPayouts();
            }
        });
        add(tabs, BorderLayout.CENTER);

        loadInstructions();
    }

    // ================================================================ Payment instructions tab

    private JPanel buildInstructionsTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("Payment instructions from the MTO",
                "Screen each transfer before payout. Approving sends a settlement request to the Partner Bank."),
                BorderLayout.NORTH);

        styleTable(instructionTable);
        panel.add(new JScrollPane(instructionTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Approve", this::approve));
        buttons.add(button("Reject", this::reject));
        buttons.add(button("Refresh", this::loadInstructions));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** READ: the payment instructions in Alpay Compliance and Risk's queue. */
    private void loadInstructions() {
        Integer orgId = account.getOrganizationId();
        if (orgId == null) {
            showError("Your account is not linked to an organization.");
            return;
        }
        try {
            instructions = new ArrayList<>();
            instructionModel.setRowCount(0);
            for (WorkRequest request : workRequestDAO.readByOrganization(orgId)) {
                if (request instanceof PaymentInstruction pi) {
                    instructions.add(pi);
                    Transfer t = pi.getTransfer();
                    instructionModel.addRow(new Object[] {
                        "#" + pi.getRequestId(),
                        t.getReference(),
                        pi.getSender().getUsername(),
                        t.getBeneficiary().getFullName(),
                        t.getBeneficiary().getPayoutMethod(),
                        String.format("%,.2f", t.getAmountGhs()),
                        pi.getRequestDate().format(DATE_FORMAT),
                        readableStatus(pi.getStatus())
                    });
                }
            }
            TableStyler.fitColumns(instructionTable);
        } catch (SQLException e) {
            showError("Could not load the payment instructions.\n" + e.getMessage());
        }
    }

    /**
     * Approves the selected instruction after screening, and sends a Settlement Request
     * to the Partner Bank's Settlement and Payouts queue (between enterprises).
     */
    private void approve() {
        PaymentInstruction instruction = selectedPendingInstruction();
        if (instruction == null) {
            return;
        }
        Transfer transfer = instruction.getTransfer();
        Beneficiary beneficiary = transfer.getBeneficiary();
        boolean momo = beneficiary.getPayoutMethod() == PayoutMethod.MOMO_WALLET;

        JCheckBox beneficiaryCheck = new JCheckBox("Beneficiary details verified");
        JCheckBox amlCheck = new JCheckBox("Fraud and AML screening clear");
        JCheckBox eligibleCheck = new JCheckBox("Transfer eligible for payout");
        JTextArea notesArea = new JTextArea(3, 36);
        notesArea.setLineWrap(true);
        notesArea.setWrapStyleWord(true);

                JPanel checks = new JPanel();
        checks.setLayout(new javax.swing.BoxLayout(checks, javax.swing.BoxLayout.Y_AXIS));
        checks.add(new JLabel(String.format("<html><b>%s</b><br>Beneficiary: %s, %s<br>%s: %s<br>"
                + "Amount: %,.2f CAD → %,.2f GHS</html>",
                transfer.getReference(), beneficiary.getFullName(), beneficiary.getPhone(),
                momo ? "MoMo wallet" : beneficiary.getBankName() + " account",
                momo ? beneficiary.getWalletNumber() : beneficiary.getAccountNumber(),
                transfer.getAmountCad(), transfer.getAmountGhs())));
        checks.add(beneficiaryCheck);
        checks.add(amlCheck);
        checks.add(eligibleCheck);
        checks.add(new JLabel("Screening notes (optional):"));

        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(checks, BorderLayout.NORTH);
        form.add(new JScrollPane(notesArea), BorderLayout.CENTER);

        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, "Screen payment instruction",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            if (!(beneficiaryCheck.isSelected() && amlCheck.isSelected() && eligibleCheck.isSelected())) {
                showError("All three screening checks must be completed before approval.");
            } else if (notesArea.getText().trim().length() > InputValidator.NOTE_MAX) {
                showError(InputValidator.tooLong("Screening notes", InputValidator.NOTE_MAX));
            } else {
                break;
            }
        }

        String notes = notesArea.getText().trim();
        try {
            // 1. Send the Settlement Request to the Partner Bank first
            SettlementRequest settlement = new SettlementRequest();
            settlement.setTransfer(transfer);
            settlement.setSender(account);
            settlement.setOrganizationId(bankSettlementPayoutsId());
            settlement.setMessage(String.format("Alpay approved %s: settle %,.2f CAD as %,.2f GHS%s.",
                    transfer.getReference(), transfer.getAmountCad(), transfer.getAmountGhs(),
                    momo ? " for MoMo payout by Alpay" : " and pay the beneficiary's bank account"));
            workRequestDAO.create(settlement);

            // 2. Close the Payment Instruction as approved
            instruction.setReceiver(account);
            instruction.setStatus("APPROVED");
            instruction.setScreeningNotes(notes.isEmpty() ? "Beneficiary, fraud and AML checks passed" : notes);
            instruction.setResolveDate(LocalDateTime.now());
            workRequestDAO.update(instruction);

            // 3. Move the transfer to its next status
            transferDAO.updateStatus(transfer.getTransferId(), TransferStatus.ALPAY_APPROVED);

            showInfo(transfer.getReference() + " approved by Alpay.\n\n"
                   + "A Settlement Request has been sent to the Partner Bank.");
            loadInstructions();
        } catch (SQLException e) {
            showError("The payment instruction could not be approved.\n" + e.getMessage());
        }
    }

    /** Rejects the selected instruction. A reason is required, for the audit trail. */
    private void reject() {
        PaymentInstruction instruction = selectedPendingInstruction();
        if (instruction == null) {
            return;
        }
        Transfer transfer = instruction.getTransfer();

        JTextArea reasonArea = new JTextArea(4, 36);
        reasonArea.setLineWrap(true);
        reasonArea.setWrapStyleWord(true);
        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(new JLabel("Reason for rejecting " + transfer.getReference() + ":"), BorderLayout.NORTH);
        form.add(new JScrollPane(reasonArea), BorderLayout.CENTER);

        String reason;
        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, "Reject payment instruction",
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
            instruction.setReceiver(account);
            instruction.setStatus("REJECTED");
            instruction.setScreeningNotes(reason);
            instruction.setResolveDate(LocalDateTime.now());
            workRequestDAO.update(instruction);
            transferDAO.updateStatus(transfer.getTransferId(), TransferStatus.REJECTED);
            showInfo(transfer.getReference() + " has been rejected by Alpay.");
            loadInstructions();
        } catch (SQLException e) {
            showError("The payment instruction could not be rejected.\n" + e.getMessage());
        }
    }

    private PaymentInstruction selectedPendingInstruction() {
        int row = instructionTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select a payment instruction in the table first.");
            return null;
        }
        PaymentInstruction instruction = instructions.get(row);
        if (!"PENDING".equals(instruction.getStatus())) {
            showInfo("This instruction has already been " + instruction.getStatus().toLowerCase() + ".");
            return null;
        }
        return instruction;
    }

    /** Finds the Partner Bank's Settlement and Payouts organization. */
    private int bankSettlementPayoutsId() throws SQLException {
        for (Enterprise enterprise : new EnterpriseDAO(GHANA_NETWORK_ID).readAll()) {
            if (enterprise instanceof PartnerBankEnterprise) {
                for (Organization org : new OrganizationDAO(enterprise.getEnterpriseId()).readAll()) {
                    if (org instanceof SettlementPayoutsOrganization) {
                        return org.getOrganizationId();
                    }
                }
            }
        }
        throw new SQLException("The Partner Bank's Settlement and Payouts organization was not found.");
    }

    // ================================================================ MoMo payouts tab

    private JPanel buildMomoTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("MoMo payouts",
                "Transfers settled by the Partner Bank and waiting for Alpay to credit the beneficiary's MoMo wallet."),
                BorderLayout.NORTH);

        styleTable(momoTable);
        panel.add(new JScrollPane(momoTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Credit wallet", this::creditWallet));
        buttons.add(button("Refresh", this::loadMomoPayouts));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** READ: settled transfers whose beneficiary is paid by MoMo wallet. */
    private void loadMomoPayouts() {
        try {
            momoTransfers = new ArrayList<>();
            momoModel.setRowCount(0);
            for (Transfer t : transferDAO.readAll()) {
                if (t.getStatus() == TransferStatus.SETTLED
                        && t.getBeneficiary().getPayoutMethod() == PayoutMethod.MOMO_WALLET) {
                    momoTransfers.add(t);
                    momoModel.addRow(new Object[] {
                        t.getReference(),
                        t.getBeneficiary().getFullName(),
                        t.getBeneficiary().getWalletNumber(),
                        String.format("%,.2f", t.getAmountGhs()),
                        t.getStatus()
                    });
                }
            }
        } catch (SQLException e) {
            showError("Could not load MoMo payouts.\n" + e.getMessage());
        }
    }

    /** Credits the beneficiary's MoMo wallet and marks the transfer Paid. */
    private void creditWallet() {
        int row = momoTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select a settled transfer in the table first.");
            return;
        }
        Transfer transfer = momoTransfers.get(row);
        int answer = JOptionPane.showConfirmDialog(this,
                String.format("Credit %,.2f GHS to %s's MoMo wallet %s?",
                        transfer.getAmountGhs(), transfer.getBeneficiary().getFullName(),
                        transfer.getBeneficiary().getWalletNumber()),
                "Credit MoMo wallet", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            transferDAO.updateStatus(transfer.getTransferId(), TransferStatus.PAID);
            showInfo(transfer.getReference() + " paid. The beneficiary's wallet has been credited.");
            loadMomoPayouts();
        } catch (SQLException e) {
            showError("The wallet could not be credited.\n" + e.getMessage());
        }
    }

    // ================================================================ helpers

    private String readableStatus(String status) {
        return switch (status) {
            case "PENDING" -> "Waiting for screening";
            case "APPROVED" -> "Approved";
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