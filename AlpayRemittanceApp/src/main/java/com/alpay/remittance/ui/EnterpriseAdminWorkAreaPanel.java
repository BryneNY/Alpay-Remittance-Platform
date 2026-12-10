package com.alpay.remittance.ui;

import com.alpay.remittance.dao.EnterpriseDAO;
import com.alpay.remittance.dao.OrganizationDAO;
import com.alpay.remittance.dao.UserAccountDAO;
import com.alpay.remittance.model.ecosystem.EcoSystem;
import com.alpay.remittance.model.enterprise.Enterprise;
import com.alpay.remittance.model.enterprise.MTOEnterprise;
import com.alpay.remittance.model.organization.ComplianceRiskOrganization;
import com.alpay.remittance.model.organization.CustomerOperationsOrganization;
import com.alpay.remittance.model.organization.CustomerServiceOrganization;
import com.alpay.remittance.model.organization.Organization;
import com.alpay.remittance.model.organization.SettlementPayoutsOrganization;
import com.alpay.remittance.model.role.Role;
import com.alpay.remittance.model.user.Person;
import com.alpay.remittance.model.user.UserAccount;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;

/**
 * The Enterprise Admin's work area: manage the staff accounts and organizations
 * of the admin's own enterprise only.
 */
public class EnterpriseAdminWorkAreaPanel extends JPanel {

    private static final int[] NETWORK_IDS = {1, 2};   // Canada, Ghana

    private final UserAccount account;
    private final UserAccountDAO userAccountDAO = new UserAccountDAO();
    private Enterprise enterprise;
    private OrganizationDAO organizationDAO;

    private List<Organization> organizations = new ArrayList<>();
    private final Map<Integer, Organization> organizationsById = new HashMap<>();

    // Staff tab
    private final DefaultTableModel staffModel = readOnlyModel(
            "Username", "Full name", "Email", "Phone", "Organization", "Role");
    private final JTable staffTable = new JTable(staffModel);
    private List<UserAccount> staff = new ArrayList<>();

    // Organizations tab
    private final DefaultTableModel orgModel = readOnlyModel("Organization", "Type", "Staff");
    private final JTable orgTable = new JTable(orgModel);

    public EnterpriseAdminWorkAreaPanel(UserAccount account) {
        this.account = account;
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 20, 20, 20));

        try {
            enterprise = findOwnEnterprise();
            organizationDAO = new OrganizationDAO(enterprise.getEnterpriseId());
        } catch (SQLException e) {
            add(new JLabel("Could not load your enterprise: " + e.getMessage()), BorderLayout.NORTH);
            return;
        }

        JLabel title = new JLabel(enterprise.getName() + " administration");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        title.setBorder(BorderFactory.createEmptyBorder(0, 4, 12, 0));
        add(title, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Staff accounts", buildStaffTab());
        tabs.addTab("Organizations", buildOrganizationsTab());
        add(tabs, BorderLayout.CENTER);

        loadAll();
    }

    /** Finds the enterprise this admin belongs to, searching both networks. */
    private Enterprise findOwnEnterprise() throws SQLException {
        Integer id = account.getEnterpriseId();
        if (id == null) {
            throw new SQLException("Your account is not linked to an enterprise.");
        }
        for (int networkId : NETWORK_IDS) {
            Enterprise found = new EnterpriseDAO(networkId).read(id);
            if (found != null) {
                return found;
            }
        }
        throw new SQLException("Enterprise " + id + " was not found.");
    }

    /** READ: the enterprise's organizations and the staff working in them. */
    private void loadAll() {
        try {
            organizations = organizationDAO.readAll();
            organizationsById.clear();
            for (Organization org : organizations) {
                organizationsById.put(org.getOrganizationId(), org);
            }

            staff = new ArrayList<>();
            staffModel.setRowCount(0);
            Map<Integer, Integer> staffCounts = new HashMap<>();
            for (UserAccount ua : userAccountDAO.readAll()) {
                Organization org = ua.getOrganizationId() == null ? null : organizationsById.get(ua.getOrganizationId());
                if (org != null) {
                    staff.add(ua);
                    staffCounts.merge(org.getOrganizationId(), 1, Integer::sum);
                    staffModel.addRow(new Object[] {
                        ua.getUsername(),
                        ua.getPerson().getFullName(),
                        ua.getPerson().getEmail(),
                        ua.getPerson().getPhone(),
                        org.getName(),
                        ua.getRole()
                    });
                }
            }

            orgModel.setRowCount(0);
            for (Organization org : organizations) {
                orgModel.addRow(new Object[] {
                    org.getName(),
                    typeLabel(typeCode(org)),
                    staffCounts.getOrDefault(org.getOrganizationId(), 0)
                });
            }
        } catch (SQLException e) {
            showError("Could not load the enterprise data.\n" + e.getMessage());
        }
    }

    // ================================================================ Staff tab

    private JPanel buildStaffTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("Staff accounts",
                "Create, edit and remove the accounts of people working in your enterprise."), BorderLayout.NORTH);

        styleTable(staffTable);
        panel.add(new JScrollPane(staffTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Add staff", this::addStaff));
        buttons.add(button("Edit", this::editStaff));
        buttons.add(button("Delete", this::deleteStaff));
        buttons.add(button("Refresh", this::loadAll));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** CREATE */
    private void addStaff() {
        if (organizations.isEmpty()) {
            showError("Add an organization first, on the Organizations tab.");
            return;
        }
        UserAccount created = showStaffForm(null);
        if (created == null) {
            return;
        }
        try {
            userAccountDAO.create(created);
            showInfo("Account " + created.getUsername() + " created.");
            loadAll();
        } catch (SQLException e) {
            showError(friendlyDuplicateMessage(e, "The account could not be created."));
        }
    }

    /** UPDATE */
    private void editStaff() {
        UserAccount selected = selectedStaff();
        if (selected == null) {
            return;
        }
        UserAccount edited = showStaffForm(selected);
        if (edited == null) {
            return;
        }
        try {
            userAccountDAO.update(edited);
            loadAll();
        } catch (SQLException e) {
            showError(friendlyDuplicateMessage(e, "The changes could not be saved."));
        }
    }

    /** DELETE */
    private void deleteStaff() {
        UserAccount selected = selectedStaff();
        if (selected == null) {
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete the account of " + selected.getPerson().getFullName() + " (" + selected.getUsername() + ")?",
                "Delete staff account", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            userAccountDAO.delete(selected.getAccountId());
            loadAll();
        } catch (SQLException e) {
            showError(selected.getPerson().getFullName() + " can't be deleted because they have sent work requests.\n"
                    + "Their records are kept for the audit trail.");
        }
    }

    private UserAccount selectedStaff() {
        int row = staffTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select a staff member in the table first.");
            return null;
        }
        return staff.get(row);
    }

    /**
     * Shows the add/edit form and returns the filled-in account, or null if cancelled.
     * The role follows from the chosen organization. When editing, a blank password keeps the old one.
     */
    private UserAccount showStaffForm(UserAccount existing) {
        Person p = existing == null ? null : existing.getPerson();
        JTextField nameField = new JTextField(p == null ? "" : p.getFullName(), 22);
        JTextField emailField = new JTextField(p == null ? "" : p.getEmail(), 22);
        JTextField phoneField = new JTextField(p == null ? "" : p.getPhone(), 22);
        JTextField countryField = new JTextField(p == null ? defaultCountry() : p.getCountry(), 22);
        JTextField usernameField = new JTextField(existing == null ? "" : existing.getUsername(), 22);
        JPasswordField passwordField = new JPasswordField(22);
        JComboBox<Organization> orgBox = new JComboBox<>(organizations.toArray(new Organization[0]));
        JLabel roleLabel = new JLabel();

        if (existing != null) {
            orgBox.setSelectedItem(organizationsById.get(existing.getOrganizationId()));
        }
        Runnable updateRole = () -> {
            Organization org = (Organization) orgBox.getSelectedItem();
            roleLabel.setText(org == null ? "-" : org.getSupportedRoles().get(0).toString());
        };
        orgBox.addActionListener(e -> updateRole.run());
        updateRole.run();

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        addRow(form, c, 0, "Full name", nameField);
        addRow(form, c, 1, "Email", emailField);
        addRow(form, c, 2, "Phone", phoneField);
        addRow(form, c, 3, "Country", countryField);
        addRow(form, c, 4, "Organization", orgBox);
        addRow(form, c, 5, "Role", roleLabel);
        addRow(form, c, 6, "Username", usernameField);
        addRow(form, c, 7, existing == null ? "Password" : "New password (optional)", passwordField);

        String title = existing == null ? "Add staff account" : "Edit staff account";
        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, title,
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return null;
            }

            String name = nameField.getText().trim();
            String email = emailField.getText().trim();
            String phone = phoneField.getText().trim();
            String country = countryField.getText().trim();
            String username = usernameField.getText().trim().toLowerCase();
            String password = new String(passwordField.getPassword());
            Organization org = (Organization) orgBox.getSelectedItem();

            String problem = null;
            if (name.isEmpty() || email.isEmpty() || country.isEmpty() || username.isEmpty()) {
                problem = "Full name, email, country and username are required.";
            } else if (name.length() > InputValidator.NAME_MAX) {
                problem = InputValidator.tooLong("Full name", InputValidator.NAME_MAX);
            } else if (email.length() > InputValidator.EMAIL_MAX) {
                problem = InputValidator.tooLong("Email", InputValidator.EMAIL_MAX);
            } else if (country.length() > InputValidator.COUNTRY_MAX) {
                problem = InputValidator.tooLong("Country", InputValidator.COUNTRY_MAX);
            } else if (!phone.isEmpty() && !InputValidator.isValidPhone(phone)) {
                problem = InputValidator.PHONE_HINT;
            } else if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
                problem = "Enter a valid email address.";
            } else if (!username.matches("[a-z0-9_]{3,30}")) {
                problem = "Usernames are 3 to 30 characters: letters, numbers and underscores only.";
            } else if (existing == null && password.length() < 8) {
                problem = "The password must be at least 8 characters.";
            } else if (existing != null && !password.isEmpty() && password.length() < 8) {
                problem = "A new password must be at least 8 characters, or leave it blank to keep the old one.";
            } else if (org == null) {
                problem = "Choose an organization.";
            }
            if (problem != null) {
                showError(problem);
                continue;
            }

            Role role = org.getSupportedRoles().get(0);
            if (existing == null) {
                Person person = new Person(0, name, email, phone, country);
                UserAccount created = new UserAccount(0, username, EcoSystem.hashPassword(password), role, person);
                created.setOrganizationId(org.getOrganizationId());
                return created;
            }
            p.setFullName(name);
            p.setEmail(email);
            p.setPhone(phone);
            p.setCountry(country);
            existing.setUsername(username);
            existing.setRole(role);
            existing.setOrganizationId(org.getOrganizationId());
            if (!password.isEmpty()) {
                existing.setPassword(EcoSystem.hashPassword(password));
            }
            return existing;
        }
    }

    // ================================================================ Organizations tab

    private JPanel buildOrganizationsTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("Organizations",
                "The departments of your enterprise. Each organization has its own work queue and role."),
                BorderLayout.NORTH);

        styleTable(orgTable);
        panel.add(new JScrollPane(orgTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Add organization", this::addOrganization));
        buttons.add(button("Rename", this::renameOrganization));
        buttons.add(button("Delete", this::deleteOrganization));
        buttons.add(button("Refresh", this::loadAll));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** CREATE: only organization types this enterprise supports and doesn't have yet. */
    private void addOrganization() {
        List<String> missing = new ArrayList<>();
        for (String type : enterprise.getSupportedOrganizations()) {
            boolean exists = organizations.stream().anyMatch(o -> typeCode(o).equals(type));
            if (!exists) {
                missing.add(type);
            }
        }
        if (missing.isEmpty()) {
            showInfo(enterprise.getName() + " already has every organization type it supports.");
            return;
        }
        String[] labels = missing.stream().map(this::typeLabel).toArray(String[]::new);
        String choice = (String) JOptionPane.showInputDialog(this, "Organization type to add:",
                "Add organization", JOptionPane.PLAIN_MESSAGE, null, labels, labels[0]);
        if (choice == null) {
            return;
        }
        String type = missing.get(java.util.Arrays.asList(labels).indexOf(choice));
        try {
            Organization org = enterprise.createOrganization(type);
            organizationDAO.create(org);
            loadAll();
        } catch (SQLException e) {
            showError("The organization could not be added.\n" + e.getMessage());
        }
    }

    /** UPDATE: only the name can change; the type is fixed. */
    private void renameOrganization() {
        Organization org = selectedOrganization();
        if (org == null) {
            return;
        }
        String name = (String) JOptionPane.showInputDialog(this, "New name for " + org.getName() + ":",
                "Rename organization", JOptionPane.PLAIN_MESSAGE, null, null, org.getName());
        if (name == null) {
            return;
        }
        name = name.trim();
        if (name.isEmpty() || name.length() > 100) {
            showError("Enter a name of 1 to 100 characters.");
            return;
        }
        try {
            org.setName(name);
            organizationDAO.update(org);
            loadAll();
        } catch (SQLException e) {
            showError("The organization could not be renamed.\n" + e.getMessage());
        }
    }

    /** DELETE: only empty organizations with no work history can be removed. */
    private void deleteOrganization() {
        Organization org = selectedOrganization();
        if (org == null) {
            return;
        }
        boolean hasStaff = staff.stream().anyMatch(s -> org.getOrganizationId() == s.getOrganizationId());
        if (hasStaff) {
            showError(org.getName() + " still has staff. Move or delete their accounts first.");
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this, "Delete the organization " + org.getName() + "?",
                "Delete organization", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            organizationDAO.delete(org.getOrganizationId());
            loadAll();
        } catch (SQLException e) {
            showError(org.getName() + " can't be deleted because its work queue has history.\n"
                    + "Work requests are kept for the audit trail.");
        }
    }

    private Organization selectedOrganization() {
        int row = orgTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select an organization in the table first.");
            return null;
        }
        return organizations.get(row);
    }

    // ================================================================ helpers

    private String typeCode(Organization org) {
        if (org instanceof CustomerOperationsOrganization) return "CUSTOMER_OPERATIONS";
        if (org instanceof ComplianceRiskOrganization) return "COMPLIANCE_RISK";
        if (org instanceof CustomerServiceOrganization) return "CUSTOMER_SERVICE";
        if (org instanceof SettlementPayoutsOrganization) return "SETTLEMENT_PAYOUTS";
        return "UNKNOWN";
    }

    private String typeLabel(String code) {
        return switch (code) {
            case "CUSTOMER_OPERATIONS" -> "Customer Operations";
            case "COMPLIANCE_RISK" -> "Compliance and Risk";
            case "CUSTOMER_SERVICE" -> "Customer Service";
            case "SETTLEMENT_PAYOUTS" -> "Settlement and Payouts";
            default -> code;
        };
    }

    private String defaultCountry() {
        return enterprise instanceof MTOEnterprise ? "Canada" : "Ghana";
    }

    private String friendlyDuplicateMessage(SQLException e, String fallback) {
        String message = e.getMessage() == null ? "" : e.getMessage();
        if (message.contains("Duplicate") && message.contains("username")) {
            return "That username is already taken. Choose another.";
        }
        if (message.contains("Duplicate") && message.contains("email")) {
            return "That email address is already used by another account.";
        }
        return fallback + "\n" + message;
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

    private void addRow(JPanel form, GridBagConstraints c, int row, String label, Component field) {
        c.gridx = 0;
        c.gridy = row;
        form.add(new JLabel(label), c);
        c.gridx = 1;
        form.add(field, c);
    }

    private void showInfo(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Alpay Remittance Platform", JOptionPane.ERROR_MESSAGE);
    }
}