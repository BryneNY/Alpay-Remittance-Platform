package com.alpay.remittance.ui;

import com.alpay.remittance.dao.DBConnection;
import com.alpay.remittance.dao.UserAccountDAO;
import com.alpay.remittance.model.ecosystem.EcoSystem;
import com.alpay.remittance.model.user.UserAccount;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.SQLException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/**
 * The main window. Shows the login form, then swaps in the work area
 * that matches the logged-in user's role.
 */
public class MainJFrame extends JFrame {

    private static final Color BRAND = new Color(0x1F3A5F);
    private static final String LOGIN_CARD = "login";
    private static final String WORK_CARD = "work";

    private final EcoSystem system = EcoSystem.getInstance();
    private final UserAccountDAO userAccountDAO = new UserAccountDAO();
    private final JPanel container = new JPanel(new CardLayout());

    private JTextField usernameField;
    private JPasswordField passwordField;
    private JLabel errorLabel;
    private JLabel userLabel;
    private JButton logoutButton;
    private JPanel workArea;

    public MainJFrame() {
        super("Alpay Remittance Platform");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1100, 720);
        setMinimumSize(new Dimension(900, 600));
        setLocationRelativeTo(null);
                setExtendedState(JFrame.MAXIMIZED_BOTH);   // open maximized so the tables have room
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);
        container.add(buildLoginPanel(), LOGIN_CARD);
        add(container, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                DBConnection.getInstance().closeConnection();
            }
        });
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(BRAND);
        header.setBorder(BorderFactory.createEmptyBorder(12, 20, 12, 20));

        JLabel title = new JLabel("Alpay Remittance Platform");
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        header.add(title, BorderLayout.WEST);

        JPanel right = new JPanel();
        right.setOpaque(false);
        userLabel = new JLabel();
        userLabel.setForeground(Color.WHITE);
        logoutButton = new JButton("Log out");
        logoutButton.setVisible(false);
        logoutButton.addActionListener(this::logoutButtonActionPerformed);
        right.add(userLabel);
        right.add(logoutButton);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private JPanel buildLoginPanel() {
        JPanel outer = new JPanel(new GridBagLayout());

        JPanel card = new JPanel(new GridBagLayout());
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xD5DCE4)),
                BorderFactory.createEmptyBorder(32, 40, 32, 40)));

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 0, 4, 0);

        JLabel heading = new JLabel("Sign in");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 24f));
        c.gridy = 0;
        card.add(heading, c);

        JLabel subtitle = new JLabel("Canada to Ghana remittances: MTO, Alpay and Partner Bank");
        subtitle.setForeground(Color.GRAY);
        c.gridy = 1;
        c.insets = new Insets(0, 0, 20, 0);
        card.add(subtitle, c);

        c.insets = new Insets(4, 0, 4, 0);
        c.gridy = 2;
        card.add(new JLabel("Username"), c);
        usernameField = new JTextField(22);
        c.gridy = 3;
        card.add(usernameField, c);

        c.gridy = 4;
        card.add(new JLabel("Password"), c);
        passwordField = new JPasswordField(22);
        c.gridy = 5;
        card.add(passwordField, c);

        errorLabel = new JLabel(" ");
        errorLabel.setForeground(new Color(0xC0392B));
        c.gridy = 6;
        card.add(errorLabel, c);

        JButton loginButton = new JButton("Log in");
        loginButton.setBackground(BRAND);
        loginButton.setForeground(Color.WHITE);
        loginButton.addActionListener(this::loginButtonActionPerformed);
        c.gridy = 7;
        c.insets = new Insets(12, 0, 0, 0);
        card.add(loginButton, c);

        // Pressing Enter in the username field moves to the password; Enter in the password logs in
        usernameField.addActionListener(e -> passwordField.requestFocusInWindow());
        passwordField.addActionListener(this::loginButtonActionPerformed);

        outer.add(card);
        return outer;
    }

    private void loginButtonActionPerformed(ActionEvent evt) {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());

        if (username.isEmpty() || password.isEmpty()) {
            errorLabel.setText("Enter your username and password.");
            return;
        }

        try {
            UserAccount account = userAccountDAO.authenticate(username, password);
            if (account == null) {
                errorLabel.setText("Incorrect username or password.");
                passwordField.setText("");
                return;
            }
            showWorkArea(account);
        } catch (SQLException e) {
            errorLabel.setText("Can't reach the database. Check that Docker is running.");
        }
    }

    /** Polymorphism: each role builds its own screen. */
    private void showWorkArea(UserAccount account) {
        workArea = account.getRole().createWorkArea(account, null, null, system);
        container.add(workArea, WORK_CARD);
        ((CardLayout) container.getLayout()).show(container, WORK_CARD);

        userLabel.setText(account.getPerson().getFullName() + "  ·  " + account.getRole() + "   ");
        logoutButton.setVisible(true);
        errorLabel.setText(" ");
    }

    private void logoutButtonActionPerformed(ActionEvent evt) {
        if (workArea != null) {
            container.remove(workArea);
            workArea = null;
        }
        usernameField.setText("");
        passwordField.setText("");
        userLabel.setText("");
        logoutButton.setVisible(false);
        ((CardLayout) container.getLayout()).show(container, LOGIN_CARD);
        usernameField.requestFocusInWindow();
    }

    public static void main(String[] args) {
        FlatLightLaf.setup();
        SwingUtilities.invokeLater(() -> new MainJFrame().setVisible(true));
    }
}