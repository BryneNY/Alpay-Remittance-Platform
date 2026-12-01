package com.alpay.remittance.ui;

import com.alpay.remittance.dao.BeneficiaryDAO;
import com.alpay.remittance.dao.OrganizationDAO;
import com.alpay.remittance.dao.TransferDAO;
import com.alpay.remittance.dao.WorkRequestDAO;
import com.alpay.remittance.model.organization.CustomerOperationsOrganization;
import com.alpay.remittance.model.organization.Organization;
import com.alpay.remittance.model.transfer.Beneficiary;
import com.alpay.remittance.model.transfer.PayoutMethod;
import com.alpay.remittance.model.transfer.Transfer;
import com.alpay.remittance.model.user.UserAccount;
import com.alpay.remittance.model.workqueue.TransferRequest;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

/**
 * The Sender's work area: manage beneficiaries, send money and track transfers.
 */
public class SenderWorkAreaPanel extends JPanel {

    // Demo pricing. A real MTO would load the exchange rate from a live rate feed.
    private static final double EXCHANGE_RATE = 8.75;     // GHS per 1 CAD
    private static final double MIN_FEE = 2.99;           // CAD
    private static final double FEE_PERCENT = 0.015;      // 1.5% of the amount
    private static final double MIN_AMOUNT = 10.00;       // CAD
    private static final double MAX_AMOUNT = 3000.00;     // CAD, a per-transfer limit for AML purposes

    private final UserAccount account;
    private final BeneficiaryDAO beneficiaryDAO;
    private final TransferDAO transferDAO = new TransferDAO();
    private final WorkRequestDAO workRequestDAO = new WorkRequestDAO();

    // Beneficiaries tab
    private final DefaultTableModel beneficiaryModel = new DefaultTableModel(
            new String[] {"Name", "Phone", "Payout method", "Wallet / account number", "Bank"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable beneficiaryTable = new JTable(beneficiaryModel);
    private List<Beneficiary> beneficiaries = new ArrayList<>();

    // Send Money tab
    private final JComboBox<Beneficiary> beneficiaryBox = new JComboBox<>();
    private final JTextField amountField = new JTextField(12);
    private final JLabel payoutValue = new JLabel("-");
    private final JLabel feeValue = new JLabel("-");
    private final JLabel rateValue = new JLabel(String.format("1 CAD = %.2f GHS", EXCHANGE_RATE));
    private final JLabel totalValue = new JLabel("-");
    private final JLabel receiveValue = new JLabel("-");

    public SenderWorkAreaPanel(UserAccount account) {
        this.account = account;
        this.beneficiaryDAO = new BeneficiaryDAO(account.getAccountId());

        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 20, 20, 20));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Beneficiaries", buildBeneficiariesTab());
        tabs.addTab("Send Money", buildSendMoneyTab());
        tabs.addTab("My Transfers", placeholder("My Transfers (coming next)"));
        add(tabs, BorderLayout.CENTER);

        loadBeneficiaries();
    }

    // ================================================================ Beneficiaries tab

    private JPanel buildBeneficiariesTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("My beneficiaries",
                "People in Ghana you send money to, by MoMo wallet or bank account."), BorderLayout.NORTH);

        beneficiaryTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        beneficiaryTable.setRowHeight(28);
        beneficiaryTable.getTableHeader().setReorderingAllowed(false);
        panel.add(new JScrollPane(beneficiaryTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        JButton addButton = new JButton("Add beneficiary");
        JButton editButton = new JButton("Edit");
        JButton deleteButton = new JButton("Delete");
        JButton refreshButton = new JButton("Refresh");
        addButton.addActionListener(e -> addBeneficiary());
        editButton.addActionListener(e -> editBeneficiary());
        deleteButton.addActionListener(e -> deleteBeneficiary());
        refreshButton.addActionListener(e -> loadBeneficiaries());
        buttons.add(addButton);
        buttons.add(editButton);
        buttons.add(deleteButton);
        buttons.add(refreshButton);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** READ: loads this sender's beneficiaries into the table and the Send Money dropdown. */
    private void loadBeneficiaries() {
        try {
            beneficiaries = beneficiaryDAO.readAll();
            beneficiaryModel.setRowCount(0);
            beneficiaryBox.removeAllItems();
            for (Beneficiary b : beneficiaries) {
                boolean momo = b.getPayoutMethod() == PayoutMethod.MOMO_WALLET;
                beneficiaryModel.addRow(new Object[] {
                    b.getFullName(),
                    b.getPhone(),
                    b.getPayoutMethod(),
                    momo ? b.getWalletNumber() : b.getAccountNumber(),
                    momo ? "" : b.getBankName()
                });
                beneficiaryBox.addItem(b);
            }
            updateQuote();
        } catch (SQLException e) {
            showError("Could not load beneficiaries.\n" + e.getMessage());
        }
    }

    /** CREATE */
    private void addBeneficiary() {
        Beneficiary created = showBeneficiaryForm(null);
        if (created == null) {
            return;
        }
        try {
            beneficiaryDAO.create(created);
            loadBeneficiaries();
        } catch (SQLException e) {
            showError("Could not add the beneficiary.\n" + e.getMessage());
        }
    }

    /** UPDATE */
    private void editBeneficiary() {
        Beneficiary selected = selectedBeneficiary();
        if (selected == null) {
            return;
        }
        Beneficiary edited = showBeneficiaryForm(selected);
        if (edited == null) {
            return;
        }
        try {
            beneficiaryDAO.update(edited);
            loadBeneficiaries();
        } catch (SQLException e) {
            showError("Could not save the changes.\n" + e.getMessage());
        }
    }

    /** DELETE */
    private void deleteBeneficiary() {
        Beneficiary selected = selectedBeneficiary();
        if (selected == null) {
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete " + selected.getFullName() + " from your beneficiaries?",
                "Delete beneficiary", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            beneficiaryDAO.delete(selected.getBeneficiaryId());
            loadBeneficiaries();
        } catch (SQLException e) {
            showError(selected.getFullName() + " can't be deleted because they already have transfers.\n"
                    + "Transfer records are kept for compliance and reconciliation.");
        }
    }

    private Beneficiary selectedBeneficiary() {
        int row = beneficiaryTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select a beneficiary in the table first.",
                    "No beneficiary selected", JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        return beneficiaries.get(row);
    }

    private Beneficiary showBeneficiaryForm(Beneficiary existing) {
        JTextField nameField = new JTextField(existing == null ? "" : existing.getFullName(), 22);
        JTextField phoneField = new JTextField(existing == null ? "" : existing.getPhone(), 22);
        JComboBox<PayoutMethod> methodBox = new JComboBox<>(PayoutMethod.values());
        JTextField walletField = new JTextField(existing == null ? "" : nullToEmpty(existing.getWalletNumber()), 22);
        JTextField bankField = new JTextField(existing == null ? "" : nullToEmpty(existing.getBankName()), 22);
        JTextField accountField = new JTextField(existing == null ? "" : nullToEmpty(existing.getAccountNumber()), 22);
        if (existing != null) {
            methodBox.setSelectedItem(existing.getPayoutMethod());
        }

        Runnable toggleFields = () -> {
            boolean momo = methodBox.getSelectedItem() == PayoutMethod.MOMO_WALLET;
            walletField.setEnabled(momo);
            bankField.setEnabled(!momo);
            accountField.setEnabled(!momo);
        };
        methodBox.addActionListener(e -> toggleFields.run());
        toggleFields.run();

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        addRow(form, c, 0, "Full name", nameField);
        addRow(form, c, 1, "Phone", phoneField);
        addRow(form, c, 2, "Payout method", methodBox);
        addRow(form, c, 3, "MoMo wallet number", walletField);
        addRow(form, c, 4, "Bank name", bankField);
        addRow(form, c, 5, "Bank account number", accountField);

        String title = existing == null ? "Add beneficiary" : "Edit beneficiary";
        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, title,
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return null;
            }

            String name = nameField.getText().trim();
            String phone = phoneField.getText().trim();
            PayoutMethod method = (PayoutMethod) methodBox.getSelectedItem();
            String wallet = walletField.getText().trim();
            String bank = bankField.getText().trim();
            String accountNumber = accountField.getText().trim();

            String problem = null;
            if (name.isEmpty() || phone.isEmpty()) {
                problem = "Full name and phone are required.";
            } else if (method == PayoutMethod.MOMO_WALLET && !wallet.matches("\\d{10}")) {
                problem = "A MoMo wallet number must be 10 digits, e.g. 0244000111.";
            } else if (method == PayoutMethod.BANK_ACCOUNT && (bank.isEmpty() || !accountNumber.matches("\\d{6,20}"))) {
                problem = "A bank payout needs a bank name and an account number of 6 to 20 digits.";
            }
            if (problem != null) {
                showError(problem);
                continue;
            }

            boolean momo = method == PayoutMethod.MOMO_WALLET;
            int id = existing == null ? 0 : existing.getBeneficiaryId();
            return new Beneficiary(id, name, phone, method,
                    momo ? wallet : null, momo ? null : bank, momo ? null : accountNumber);
        }
    }

    // ================================================================ Send Money tab

    private JPanel buildSendMoneyTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 16));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("Send money to Ghana",
                String.format("Send between %.0f and %,.0f CAD per transfer. The quote updates as you type.",
                        MIN_AMOUNT, MAX_AMOUNT)), BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 4, 6, 16);
        c.anchor = GridBagConstraints.WEST;

        addRow(form, c, 0, "Beneficiary", beneficiaryBox);
        addRow(form, c, 1, "Amount to send (CAD)", amountField);
        addRow(form, c, 2, "Payout method", payoutValue);
        addRow(form, c, 3, "Transfer fee", feeValue);
        addRow(form, c, 4, "Exchange rate", rateValue);
        addRow(form, c, 5, "Total you pay", totalValue);
        addRow(form, c, 6, "Beneficiary receives", receiveValue);
        totalValue.setFont(totalValue.getFont().deriveFont(Font.BOLD));
        receiveValue.setFont(receiveValue.getFont().deriveFont(Font.BOLD));

        JButton sendButton = new JButton("Send money");
        sendButton.addActionListener(e -> sendMoney());
        c.gridx = 1;
        c.gridy = 7;
        c.insets = new Insets(16, 4, 6, 16);
        form.add(sendButton, c);

        JPanel holder = new JPanel(new BorderLayout());
        holder.add(form, BorderLayout.NORTH);
        panel.add(holder, BorderLayout.CENTER);

        beneficiaryBox.addActionListener(e -> updateQuote());
        amountField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateQuote(); }
            @Override public void removeUpdate(DocumentEvent e) { updateQuote(); }
            @Override public void changedUpdate(DocumentEvent e) { updateQuote(); }
        });
        return panel;
    }

    /** Recalculates the fee, total and cedi amount every time the amount or beneficiary changes. */
    private void updateQuote() {
        Beneficiary selected = (Beneficiary) beneficiaryBox.getSelectedItem();
        payoutValue.setText(selected == null ? "-" : selected.getPayoutMethod().toString());

        Double amount = parseAmount();
        if (amount == null) {
            feeValue.setText("-");
            totalValue.setText("-");
            receiveValue.setText("-");
            return;
        }
        double fee = feeFor(amount);
        feeValue.setText(String.format("%,.2f CAD", fee));
        totalValue.setText(String.format("%,.2f CAD", amount + fee));
        receiveValue.setText(String.format("%,.2f GHS", round2(amount * EXCHANGE_RATE)));
    }

    /**
     * Creates the transfer and a Transfer Request in the MTO's work queue.
     * This is the first step of the remittance flow.
     */
    private void sendMoney() {
        Beneficiary beneficiary = (Beneficiary) beneficiaryBox.getSelectedItem();
        if (beneficiary == null) {
            showError("Add a beneficiary first, on the Beneficiaries tab.");
            return;
        }
        Double amount = parseAmount();
        if (amount == null) {
            showError("Enter the amount to send, for example 150 or 150.50.");
            return;
        }
        if (amount < MIN_AMOUNT || amount > MAX_AMOUNT) {
            showError(String.format("The amount must be between %.2f and %,.2f CAD.", MIN_AMOUNT, MAX_AMOUNT));
            return;
        }

        double fee = feeFor(amount);
        String summary = String.format(
                "Send %,.2f CAD to %s?%n%nFee: %,.2f CAD%nTotal you pay: %,.2f CAD%nThey receive: %,.2f GHS by %s",
                amount, beneficiary.getFullName(), fee, amount + fee,
                round2(amount * EXCHANGE_RATE), beneficiary.getPayoutMethod());
        int answer = JOptionPane.showConfirmDialog(this, summary, "Confirm transfer",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) {
            return;
        }

        Transfer transfer = new Transfer(account, beneficiary, amount, fee, EXCHANGE_RATE);
        try {
            transferDAO.create(transfer);
            try {
                TransferRequest request = new TransferRequest();
                request.setTransfer(transfer);
                request.setSender(account);
                request.setOrganizationId(mtoCustomerOperationsId());
                request.setMessage(String.format("Send %,.2f CAD to %s", amount, beneficiary.getFullName()));
                workRequestDAO.create(request);
            } catch (SQLException e) {
                transferDAO.delete(transfer.getTransferId());   // don't leave a transfer without its request
                throw e;
            }
            JOptionPane.showMessageDialog(this,
                    "Transfer " + transfer.getReference() + " submitted.\n\n"
                  + "Status: Submitted. The MTO will verify it next, and you can follow it on My Transfers.",
                    "Transfer submitted", JOptionPane.INFORMATION_MESSAGE);
            amountField.setText("");
        } catch (SQLException e) {
            showError("The transfer could not be submitted.\n" + e.getMessage());
        }
    }

    /** Finds the MTO's Customer Operations organization, whose queue receives transfer requests. */
    private int mtoCustomerOperationsId() throws SQLException {
        Integer mtoId = account.getEnterpriseId();
        if (mtoId == null) {
            throw new SQLException("Your account is not linked to an MTO.");
        }
        for (Organization org : new OrganizationDAO(mtoId).readAll()) {
            if (org instanceof CustomerOperationsOrganization) {
                return org.getOrganizationId();
            }
        }
        throw new SQLException("The MTO's Customer Operations organization was not found.");
    }

    private Double parseAmount() {
        String text = amountField.getText().trim().replace(",", "");
        if (text.isEmpty()) {
            return null;
        }
        try {
            double value = Double.parseDouble(text);
            return value > 0 ? round2(value) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private double feeFor(double amount) {
        return round2(Math.max(MIN_FEE, amount * FEE_PERCENT));
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    // ================================================================ helpers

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

    private void addRow(JPanel form, GridBagConstraints c, int row, String label, Component field) {
        c.gridx = 0;
        c.gridy = row;
        form.add(new JLabel(label), c);
        c.gridx = 1;
        form.add(field, c);
    }

    private JPanel placeholder(String text) {
        JPanel panel = new JPanel();
        panel.add(new JLabel(text));
        return panel;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.ERROR_MESSAGE);
    }
}