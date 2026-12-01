package com.alpay.remittance.ui;

import com.alpay.remittance.dao.BeneficiaryDAO;
import com.alpay.remittance.model.transfer.Beneficiary;
import com.alpay.remittance.model.transfer.PayoutMethod;
import com.alpay.remittance.model.user.UserAccount;
import java.awt.BorderLayout;
import java.awt.Color;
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
import javax.swing.table.DefaultTableModel;

/**
 * The Sender's work area: manage beneficiaries, send money and track transfers.
 */
public class SenderWorkAreaPanel extends JPanel {

    private final UserAccount account;
    private final BeneficiaryDAO beneficiaryDAO;

    private final DefaultTableModel beneficiaryModel = new DefaultTableModel(
            new String[] {"Name", "Phone", "Payout method", "Wallet / account number", "Bank"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;   // edits go through the form, not the table
        }
    };
    private final JTable beneficiaryTable = new JTable(beneficiaryModel);
    private List<Beneficiary> beneficiaries = new ArrayList<>();

    public SenderWorkAreaPanel(UserAccount account) {
        this.account = account;
        this.beneficiaryDAO = new BeneficiaryDAO(account.getAccountId());

        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 20, 20, 20));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Beneficiaries", buildBeneficiariesTab());
        tabs.addTab("Send Money", placeholder("Send Money (coming next)"));
        tabs.addTab("My Transfers", placeholder("My Transfers (coming next)"));
        add(tabs, BorderLayout.CENTER);

        loadBeneficiaries();
    }

    // ---------------------------------------------------------------- Beneficiaries tab

    private JPanel buildBeneficiariesTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));

        JPanel top = new JPanel(new BorderLayout());
        JLabel heading = new JLabel("My beneficiaries");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 18f));
        JLabel hint = new JLabel("People in Ghana you send money to, by MoMo wallet or bank account.");
        hint.setForeground(Color.GRAY);
        top.add(heading, BorderLayout.NORTH);
        top.add(hint, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);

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

    /** READ: loads this sender's beneficiaries from MySQL into the table. */
    private void loadBeneficiaries() {
        try {
            beneficiaries = beneficiaryDAO.readAll();
            beneficiaryModel.setRowCount(0);
            for (Beneficiary b : beneficiaries) {
                boolean momo = b.getPayoutMethod() == PayoutMethod.MOMO_WALLET;
                beneficiaryModel.addRow(new Object[] {
                    b.getFullName(),
                    b.getPhone(),
                    b.getPayoutMethod(),
                    momo ? b.getWalletNumber() : b.getAccountNumber(),
                    momo ? "" : b.getBankName()
                });
            }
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
            // MySQL refuses to delete a beneficiary that already has transfers, to protect the records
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

    /**
     * Shows the add/edit form. Returns the filled-in beneficiary, or null if cancelled.
     * Keeps the form open until the details are valid.
     */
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
                continue;   // reopen the form with what was typed
            }

            boolean momo = method == PayoutMethod.MOMO_WALLET;
            int id = existing == null ? 0 : existing.getBeneficiaryId();
            return new Beneficiary(id, name, phone, method,
                    momo ? wallet : null, momo ? null : bank, momo ? null : accountNumber);
        }
    }

    // ---------------------------------------------------------------- helpers

    private void addRow(JPanel form, GridBagConstraints c, int row, String label, java.awt.Component field) {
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