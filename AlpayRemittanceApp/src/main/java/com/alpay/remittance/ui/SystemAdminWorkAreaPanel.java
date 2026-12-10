package com.alpay.remittance.ui;

import com.alpay.remittance.dao.EnterpriseDAO;
import com.alpay.remittance.dao.OrganizationDAO;
import com.alpay.remittance.dao.TransferDAO;
import com.alpay.remittance.dao.UserAccountDAO;
import com.alpay.remittance.model.ecosystem.EcoSystem;
import com.alpay.remittance.model.ecosystem.Network;
import com.alpay.remittance.model.enterprise.AlpayEnterprise;
import com.alpay.remittance.model.enterprise.Enterprise;
import com.alpay.remittance.model.enterprise.MTOEnterprise;
import com.alpay.remittance.model.enterprise.PartnerBankEnterprise;
import com.alpay.remittance.model.organization.Organization;
import com.alpay.remittance.model.role.EnterpriseAdminRole;
import com.alpay.remittance.model.transfer.Transfer;
import com.alpay.remittance.model.transfer.TransferStatus;
import com.alpay.remittance.model.user.Person;
import com.alpay.remittance.model.user.UserAccount;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * The System Admin's work area: a platform overview, enterprise management across
 * both networks, and the Enterprise Admin accounts that run each enterprise.
 */
public class SystemAdminWorkAreaPanel extends JPanel {

    private static final int CANADA = 1;
    private static final int GHANA = 2;
    private static final Map<Integer, String> NETWORK_NAMES = Map.of(CANADA, "Canada", GHANA, "Ghana");

    private final UserAccountDAO userAccountDAO = new UserAccountDAO();
    private final TransferDAO transferDAO = new TransferDAO();

    private List<Enterprise> enterprises = new ArrayList<>();
    private final Map<Integer, Integer> networkOf = new LinkedHashMap<>();   // enterprise id -> network id
    private List<UserAccount> allAccounts = new ArrayList<>();

    // Overview tab
    private final JLabel enterprisesValue = statValue();
    private final JLabel accountsValue = statValue();
    private final JLabel transfersValue = statValue();
    private final JLabel volumeValue = statValue();
    private final BarChart statusChart = new BarChart();

    // Enterprises tab
    private final DefaultTableModel enterpriseModel = readOnlyModel(
            "Network", "Enterprise", "Type", "Organizations", "Staff and admins");
    private final JTable enterpriseTable = new JTable(enterpriseModel);

    // Enterprise admins tab
    private final DefaultTableModel adminModel = readOnlyModel("Username", "Full name", "Email", "Enterprise");
    private final JTable adminTable = new JTable(adminModel);
    private List<UserAccount> admins = new ArrayList<>();

    public SystemAdminWorkAreaPanel(UserAccount account) {
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 20, 20, 20));

        JLabel title = new JLabel("Platform administration");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        title.setBorder(BorderFactory.createEmptyBorder(0, 4, 12, 0));
        add(title, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Overview", buildOverviewTab());
        tabs.addTab("Enterprises", buildEnterprisesTab());
        tabs.addTab("Enterprise admins", buildAdminsTab());
        tabs.addChangeListener(e -> loadAll());
        add(tabs, BorderLayout.CENTER);

        loadAll();
    }

    /** READ: enterprises from both networks, all accounts and all transfers. */
    private void loadAll() {
        try {
            enterprises = new ArrayList<>();
            networkOf.clear();
            for (int networkId : NETWORK_NAMES.keySet().stream().sorted().toList()) {
                for (Enterprise e : new EnterpriseDAO(networkId).readAll()) {
                    enterprises.add(e);
                    networkOf.put(e.getEnterpriseId(), networkId);
                }
            }
            allAccounts = userAccountDAO.readAll();

            // Enterprises table
            enterpriseModel.setRowCount(0);
            for (Enterprise e : enterprises) {
                List<Organization> orgs = new OrganizationDAO(e.getEnterpriseId()).readAll();
                enterpriseModel.addRow(new Object[] {
                    NETWORK_NAMES.get(networkOf.get(e.getEnterpriseId())),
                    e.getName(),
                    typeLabel(e),
                    orgs.size(),
                    linkedAccounts(e, orgs)
                });
            }

            // Enterprise admins table
            admins = new ArrayList<>();
            adminModel.setRowCount(0);
            for (UserAccount ua : allAccounts) {
                if (ua.getRole() instanceof EnterpriseAdminRole) {
                    admins.add(ua);
                    adminModel.addRow(new Object[] {
                        ua.getUsername(), ua.getPerson().getFullName(), ua.getPerson().getEmail(),
                        enterpriseName(ua.getEnterpriseId())
                    });
                }
            }

            // Overview
            List<Transfer> transfers = transferDAO.readAll();
            double volume = 0;
            Map<String, Integer> byStatus = new LinkedHashMap<>();
            for (TransferStatus s : TransferStatus.values()) {
                byStatus.put(s.toString(), 0);
            }
            for (Transfer t : transfers) {
                byStatus.merge(t.getStatus().toString(), 1, Integer::sum);
                if (t.getStatus() != TransferStatus.REJECTED) {
                    volume += t.getAmountCad();
                }
            }
            enterprisesValue.setText(String.valueOf(enterprises.size()));
            accountsValue.setText(String.valueOf(allAccounts.size()));
            transfersValue.setText(String.valueOf(transfers.size()));
            volumeValue.setText(String.format("%,.2f CAD", volume));
            statusChart.setData(byStatus);
        } catch (SQLException e) {
            showError("Could not load the platform data.\n" + e.getMessage());
        }
    }

    // ================================================================ Overview tab

    private JPanel buildOverviewTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 16));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));

        JPanel stats = new JPanel(new GridLayout(1, 4, 12, 0));
        stats.add(statCard("Enterprises", enterprisesValue));
        stats.add(statCard("User accounts", accountsValue));
        stats.add(statCard("Transfers", transfersValue));
        stats.add(statCard("Value sent (excl. rejected)", volumeValue));
        panel.add(stats, BorderLayout.NORTH);

        JPanel chartPart = new JPanel(new BorderLayout(0, 8));
        JLabel chartTitle = new JLabel("Transfers by status");
        chartTitle.setFont(chartTitle.getFont().deriveFont(Font.BOLD, 15f));
        chartPart.add(chartTitle, BorderLayout.NORTH);
        chartPart.add(statusChart, BorderLayout.CENTER);
        panel.add(chartPart, BorderLayout.CENTER);
        return panel;
    }

    private JPanel statCard(String label, JLabel value) {
        JPanel card = new JPanel(new BorderLayout(0, 4));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xD5DCE4)),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)));
        JLabel name = new JLabel(label);
        name.setForeground(Color.GRAY);
        card.add(name, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    private static JLabel statValue() {
        JLabel label = new JLabel("-");
        label.setFont(label.getFont().deriveFont(Font.BOLD, 22f));
        return label;
    }

    /** A simple bar chart drawn with Java 2D graphics. */
    private static class BarChart extends JPanel {
        private static final Color BAR = new Color(0x1F3A5F);
        private Map<String, Integer> data = new LinkedHashMap<>();

        BarChart() {
            setPreferredSize(new Dimension(600, 300));
        }

        void setData(Map<String, Integer> data) {
            this.data = data;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (data.isEmpty()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            FontMetrics fm = g2.getFontMetrics();

            int max = Math.max(1, data.values().stream().mapToInt(Integer::intValue).max().orElse(1));
            int left = 20, bottom = getHeight() - 30, top = 20;
            int slot = (getWidth() - 2 * left) / data.size();
            int barWidth = Math.max(10, (int) (slot * 0.55));

            int i = 0;
            for (Map.Entry<String, Integer> entry : data.entrySet()) {
                int x = left + i * slot + (slot - barWidth) / 2;
                int height = (int) ((bottom - top) * (entry.getValue() / (double) max));
                g2.setColor(BAR);
                g2.fillRect(x, bottom - height, barWidth, height);

                g2.setColor(Color.DARK_GRAY);
                String count = String.valueOf(entry.getValue());
                g2.drawString(count, x + (barWidth - fm.stringWidth(count)) / 2, bottom - height - 4);
                String label = entry.getKey();
                g2.drawString(label, left + i * slot + (slot - fm.stringWidth(label)) / 2, bottom + 18);
                i++;
            }
            g2.setColor(new Color(0xD5DCE4));
            g2.drawLine(left, bottom, getWidth() - left, bottom);
        }
    }

    // ================================================================ Enterprises tab

    private JPanel buildEnterprisesTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("Enterprises",
                "Every company on the platform, across the Canada and Ghana networks."), BorderLayout.NORTH);

        styleTable(enterpriseTable);
        panel.add(new JScrollPane(enterpriseTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Add enterprise", this::addEnterprise));
        buttons.add(button("Rename", this::renameEnterprise));
        buttons.add(button("Delete", this::deleteEnterprise));
        buttons.add(button("Refresh", this::loadAll));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** CREATE: adds an enterprise and automatically creates the organizations it supports. */
    private void addEnterprise() {
        JTextField nameField = new JTextField(22);
        JComboBox<String> typeBox = new JComboBox<>(new String[] {"MTO", "Partner Bank", "Alpay"});
        JLabel networkLabel = new JLabel();
        Runnable updateNetwork = () -> networkLabel.setText(
                "MTO".equals(typeBox.getSelectedItem()) ? "Canada" : "Ghana");
        typeBox.addActionListener(e -> updateNetwork.run());
        updateNetwork.run();

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        addRow(form, c, 0, "Enterprise name", nameField);
        addRow(form, c, 1, "Type", typeBox);
        addRow(form, c, 2, "Network", networkLabel);

        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, "Add enterprise",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            String name = nameField.getText().trim();
            String type = (String) typeBox.getSelectedItem();
            if (name.isEmpty() || name.length() > 100) {
                showError("Enter a name of 1 to 100 characters.");
                continue;
            }
            if ("Alpay".equals(type) && enterprises.stream().anyMatch(e -> e instanceof AlpayEnterprise)) {
                showError("The platform already has Alpay. There can only be one, since Alpay operates the platform.");
                continue;
            }

            int networkId = "MTO".equals(type) ? CANADA : GHANA;
            String code = switch (type) {
                case "MTO" -> "MTO";
                case "Alpay" -> "ALPAY";
                default -> "PARTNER_BANK";
            };
            try {
                Network network = new Network(NETWORK_NAMES.get(networkId));
                network.setNetworkId(networkId);
                Enterprise enterprise = network.createEnterprise(name, code);
                new EnterpriseDAO(networkId).create(enterprise);

                OrganizationDAO orgDAO = new OrganizationDAO(enterprise.getEnterpriseId());
                for (String orgType : enterprise.getSupportedOrganizations()) {
                    orgDAO.create(enterprise.createOrganization(orgType));
                }
                showInfo(name + " was added to the " + network.getName() + " network, with "
                        + enterprise.getSupportedOrganizations().size() + " organization(s).\n"
                        + "Next, create its Enterprise Admin on the Enterprise admins tab.");
                loadAll();
            } catch (SQLException e) {
                String message = e.getMessage() == null ? "" : e.getMessage();
                showError(message.contains("Duplicate") ? "An enterprise with that name already exists."
                        : "The enterprise could not be added.\n" + message);
            }
            return;
        }
    }

    /** UPDATE: renames the selected enterprise. */
    private void renameEnterprise() {
        Enterprise enterprise = selectedEnterprise();
        if (enterprise == null) {
            return;
        }
        String name = (String) JOptionPane.showInputDialog(this, "New name for " + enterprise.getName() + ":",
                "Rename enterprise", JOptionPane.PLAIN_MESSAGE, null, null, enterprise.getName());
        if (name == null) {
            return;
        }
        name = name.trim();
        if (name.isEmpty() || name.length() > 100) {
            showError("Enter a name of 1 to 100 characters.");
            return;
        }
        try {
            enterprise.setName(name);
            new EnterpriseDAO(networkOf.get(enterprise.getEnterpriseId())).update(enterprise);
            loadAll();
        } catch (SQLException e) {
            String message = e.getMessage() == null ? "" : e.getMessage();
            showError(message.contains("Duplicate") ? "An enterprise with that name already exists."
                    : "The enterprise could not be renamed.\n" + message);
        }
    }

    /** DELETE: only enterprises with no accounts and no work history can be removed. */
    private void deleteEnterprise() {
        Enterprise enterprise = selectedEnterprise();
        if (enterprise == null) {
            return;
        }
        try {
            List<Organization> orgs = new OrganizationDAO(enterprise.getEnterpriseId()).readAll();
            int linked = linkedAccounts(enterprise, orgs);
            if (linked > 0) {
                showError(enterprise.getName() + " still has " + linked + " account(s).\n"
                        + "Delete its staff and admin accounts first.");
                return;
            }
        } catch (SQLException e) {
            showError("Could not check the enterprise.\n" + e.getMessage());
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete " + enterprise.getName() + " and its organizations?",
                "Delete enterprise", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            new EnterpriseDAO(networkOf.get(enterprise.getEnterpriseId())).delete(enterprise.getEnterpriseId());
            loadAll();
        } catch (SQLException e) {
            showError(enterprise.getName() + " can't be deleted because its organizations have work history.\n"
                    + "Work requests are kept for the audit trail.");
        }
    }

    private Enterprise selectedEnterprise() {
        int row = enterpriseTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select an enterprise in the table first.");
            return null;
        }
        return enterprises.get(row);
    }

    /** Counts the accounts linked to an enterprise: its admins, customers and staff. */
    private int linkedAccounts(Enterprise enterprise, List<Organization> orgs) {
        int count = 0;
        for (UserAccount ua : allAccounts) {
            boolean direct = ua.getEnterpriseId() != null && ua.getEnterpriseId() == enterprise.getEnterpriseId();
            boolean viaOrg = ua.getOrganizationId() != null
                    && orgs.stream().anyMatch(o -> o.getOrganizationId() == ua.getOrganizationId());
            if (direct || viaOrg) {
                count++;
            }
        }
        return count;
    }

    // ================================================================ Enterprise admins tab

    private JPanel buildAdminsTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 8, 8, 8));
        panel.add(heading("Enterprise admins",
                "The people who manage each enterprise's staff and organizations."), BorderLayout.NORTH);

        styleTable(adminTable);
        panel.add(new JScrollPane(adminTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Add admin", this::addAdmin));
        buttons.add(button("Edit", this::editAdmin));
        buttons.add(button("Delete", this::deleteAdmin));
        buttons.add(button("Refresh", this::loadAll));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** CREATE */
    private void addAdmin() {
        if (enterprises.isEmpty()) {
            showError("Add an enterprise first.");
            return;
        }
        UserAccount created = showAdminForm(null);
        if (created == null) {
            return;
        }
        try {
            userAccountDAO.create(created);
            showInfo("Admin account " + created.getUsername() + " created.");
            loadAll();
        } catch (SQLException e) {
            showError(friendlyDuplicateMessage(e, "The admin account could not be created."));
        }
    }

    /** UPDATE */
    private void editAdmin() {
        UserAccount selected = selectedAdmin();
        if (selected == null) {
            return;
        }
        UserAccount edited = showAdminForm(selected);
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
    private void deleteAdmin() {
        UserAccount selected = selectedAdmin();
        if (selected == null) {
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete the admin account " + selected.getUsername() + " (" + selected.getPerson().getFullName() + ")?",
                "Delete admin account", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            userAccountDAO.delete(selected.getAccountId());
            loadAll();
        } catch (SQLException e) {
            showError("The admin account could not be deleted.\n" + e.getMessage());
        }
    }

    private UserAccount selectedAdmin() {
        int row = adminTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select an admin in the table first.");
            return null;
        }
        return admins.get(row);
    }

    private UserAccount showAdminForm(UserAccount existing) {
        Person p = existing == null ? null : existing.getPerson();
        JTextField nameField = new JTextField(p == null ? "" : p.getFullName(), 22);
        JTextField emailField = new JTextField(p == null ? "" : p.getEmail(), 22);
        JTextField phoneField = new JTextField(p == null ? "" : p.getPhone(), 22);
        JComboBox<Enterprise> enterpriseBox = new JComboBox<>(enterprises.toArray(new Enterprise[0]));
        JTextField usernameField = new JTextField(existing == null ? "" : existing.getUsername(), 22);
        JPasswordField passwordField = new JPasswordField(22);
        if (existing != null) {
            for (Enterprise e : enterprises) {
                if (existing.getEnterpriseId() != null && e.getEnterpriseId() == existing.getEnterpriseId()) {
                    enterpriseBox.setSelectedItem(e);
                }
            }
        }

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        addRow(form, c, 0, "Full name", nameField);
        addRow(form, c, 1, "Email", emailField);
        addRow(form, c, 2, "Phone", phoneField);
        addRow(form, c, 3, "Enterprise", enterpriseBox);
        addRow(form, c, 4, "Username", usernameField);
        addRow(form, c, 5, existing == null ? "Password" : "New password (optional)", passwordField);

        String title = existing == null ? "Add enterprise admin" : "Edit enterprise admin";
        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, title,
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return null;
            }
            String name = nameField.getText().trim();
            String email = emailField.getText().trim();
            String phone = phoneField.getText().trim();
            String username = usernameField.getText().trim().toLowerCase();
            String password = new String(passwordField.getPassword());
            Enterprise enterprise = (Enterprise) enterpriseBox.getSelectedItem();

            String problem = null;
            if (name.isEmpty() || email.isEmpty() || username.isEmpty()) {
                problem = "Full name, email and username are required.";
            } else if (name.length() > InputValidator.NAME_MAX) {
                problem = InputValidator.tooLong("Full name", InputValidator.NAME_MAX);
            } else if (email.length() > InputValidator.EMAIL_MAX) {
                problem = InputValidator.tooLong("Email", InputValidator.EMAIL_MAX);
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
            } else if (enterprise == null) {
                problem = "Choose an enterprise.";
            }
            if (problem != null) {
                showError(problem);
                continue;
            }

            String country = enterprise instanceof MTOEnterprise ? "Canada" : "Ghana";
            if (existing == null) {
                Person person = new Person(0, name, email, phone, country);
                UserAccount created = new UserAccount(0, username, EcoSystem.hashPassword(password),
                        new EnterpriseAdminRole(), person);
                created.setEnterpriseId(enterprise.getEnterpriseId());
                return created;
            }
            p.setFullName(name);
            p.setEmail(email);
            p.setPhone(phone);
            p.setCountry(country);
            existing.setUsername(username);
            existing.setEnterpriseId(enterprise.getEnterpriseId());
            if (!password.isEmpty()) {
                existing.setPassword(EcoSystem.hashPassword(password));
            }
            return existing;
        }
    }

    // ================================================================ helpers

    private String typeLabel(Enterprise e) {
        if (e instanceof MTOEnterprise) return "MTO";
        if (e instanceof AlpayEnterprise) return "Alpay";
        if (e instanceof PartnerBankEnterprise) return "Partner Bank";
        return "Unknown";
    }

    private String enterpriseName(Integer id) {
        if (id == null) {
            return "-";
        }
        for (Enterprise e : enterprises) {
            if (e.getEnterpriseId() == id) {
                return e.getName();
            }
        }
        return "-";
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