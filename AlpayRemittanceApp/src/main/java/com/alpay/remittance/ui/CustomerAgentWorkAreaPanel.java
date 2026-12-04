package com.alpay.remittance.ui;

import com.alpay.remittance.dao.WorkRequestDAO;
import com.alpay.remittance.model.transfer.Beneficiary;
import com.alpay.remittance.model.transfer.PayoutMethod;
import com.alpay.remittance.model.transfer.Transfer;
import com.alpay.remittance.model.user.UserAccount;
import com.alpay.remittance.model.workqueue.CustomerQuery;
import com.alpay.remittance.model.workqueue.WorkRequest;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;

/**
 * The Alpay Customer Agent's work area: answer senders' questions about their transfers,
 * using each transfer's live status and its full history across the three enterprises.
 */
public class CustomerAgentWorkAreaPanel extends JPanel {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final UserAccount account;
    private final WorkRequestDAO workRequestDAO = new WorkRequestDAO();

    private final DefaultTableModel queryModel = new DefaultTableModel(
            new String[] {"Request", "Transfer", "From sender", "Asked on", "Question", "Status"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable queryTable = new JTable(queryModel);
    private final JTextArea detailsArea = new JTextArea();
    private List<CustomerQuery> queries = new ArrayList<>();

    public CustomerAgentWorkAreaPanel(UserAccount account) {
        this.account = account;
        setLayout(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(20, 28, 20, 28));

        JPanel top = new JPanel(new BorderLayout());
        JLabel heading = new JLabel("Customer queries");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 18f));
        JLabel hint = new JLabel("Select a query to see the transfer's live status and history, then reply to the sender.");
        hint.setForeground(Color.GRAY);
        top.add(heading, BorderLayout.NORTH);
        top.add(hint, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        queryTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        queryTable.setRowHeight(28);
        queryTable.getTableHeader().setReorderingAllowed(false);
        queryTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showDetails();
            }
        });

        JPanel queuePart = new JPanel(new BorderLayout(0, 8));
        queuePart.add(new JScrollPane(queryTable), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.add(button("Reply", this::reply));
        buttons.add(button("Refresh", this::loadQueries));
        queuePart.add(buttons, BorderLayout.SOUTH);

        detailsArea.setEditable(false);
        detailsArea.setLineWrap(true);
        detailsArea.setWrapStyleWord(true);
        detailsArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        detailsArea.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        detailsArea.setText("Select a query to see the transfer details.");

        JPanel detailsPart = new JPanel(new BorderLayout(0, 8));
        JLabel detailsHeading = new JLabel("Transfer details and history");
        detailsHeading.setFont(detailsHeading.getFont().deriveFont(Font.BOLD, 15f));
        detailsPart.add(detailsHeading, BorderLayout.NORTH);
        detailsPart.add(new JScrollPane(detailsArea), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, queuePart, detailsPart);
        split.setResizeWeight(0.5);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        loadQueries();
    }

    /** READ: the customer queries in Alpay Customer Service's queue. */
    private void loadQueries() {
        Integer orgId = account.getOrganizationId();
        if (orgId == null) {
            showError("Your account is not linked to an organization.");
            return;
        }
        try {
            queries = new ArrayList<>();
            queryModel.setRowCount(0);
            for (WorkRequest request : workRequestDAO.readByOrganization(orgId)) {
                if (request instanceof CustomerQuery q) {
                    queries.add(q);
                    queryModel.addRow(new Object[] {
                        "#" + q.getRequestId(),
                        q.getTransfer().getReference(),
                        q.getSender().getUsername(),
                        q.getRequestDate().format(DATE_FORMAT),
                        q.getQuestion(),
                        "RESOLVED".equals(q.getStatus()) ? "Answered" : "Waiting for reply"
                    });
                }
            }
            detailsArea.setText("Select a query to see the transfer details.");
        } catch (SQLException e) {
            showError("Could not load the queries.\n" + e.getMessage());
        }
    }

    /** Shows the selected query's transfer: its live status and every step it has passed through. */
    private void showDetails() {
        int row = queryTable.getSelectedRow();
        if (row < 0) {
            return;
        }
        CustomerQuery query = queries.get(row);
        Transfer t = query.getTransfer();
        Beneficiary b = t.getBeneficiary();
        boolean momo = b.getPayoutMethod() == PayoutMethod.MOMO_WALLET;

        StringBuilder text = new StringBuilder();
        text.append(String.format("Transfer      %s%n", t.getReference()));
        text.append(String.format("Status        %s%n", t.getStatus()));
        text.append(String.format("Amount        %,.2f CAD  ->  %,.2f GHS%n", t.getAmountCad(), t.getAmountGhs()));
        text.append(String.format("Beneficiary   %s, %s%n", b.getFullName(),
                momo ? "MoMo wallet " + b.getWalletNumber()
                     : b.getBankName() + " account " + b.getAccountNumber()));
        text.append(String.format("Submitted     %s%n%n", t.getCreatedAt().format(DATE_FORMAT)));

        text.append(String.format("Question      %s%n", query.getQuestion()));
        if ("RESOLVED".equals(query.getStatus())) {
            text.append(String.format("Reply         %s%n", query.getResponse()));
        }

        text.append(String.format("%nHistory%n"));
        try {
            for (WorkRequest step : workRequestDAO.readByTransfer(t.getTransferId())) {
                text.append(String.format("  %s  %-20s %-9s from %-18s handled by %s%n",
                        step.getRequestDate().format(DATE_FORMAT),
                        step.getRequestType(),
                        step.getStatus(),
                        step.getSender().getUsername(),
                        step.getReceiver() == null ? "-" : step.getReceiver().getUsername()));
            }
        } catch (SQLException e) {
            text.append("  Could not load the history: ").append(e.getMessage());
        }
        detailsArea.setText(text.toString());
        detailsArea.setCaretPosition(0);
    }

    /** Answers the selected query. The reply appears on the sender's My Transfers tab. */
    private void reply() {
        int row = queryTable.getSelectedRow();
        if (row < 0) {
            showInfo("Select a query in the table first.");
            return;
        }
        CustomerQuery query = queries.get(row);
        if ("RESOLVED".equals(query.getStatus())) {
            showInfo("This query has already been answered.");
            return;
        }

        JTextArea replyArea = new JTextArea(5, 40);
        replyArea.setLineWrap(true);
        replyArea.setWrapStyleWord(true);
        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(new JLabel("<html><b>" + query.getTransfer().getReference() + "</b> (status: "
                + query.getTransfer().getStatus() + ")<br>Question: " + query.getQuestion()
                + "<br><br>Your reply:</html>"), BorderLayout.NORTH);
        form.add(new JScrollPane(replyArea), BorderLayout.CENTER);

        String reply;
        while (true) {
            int result = JOptionPane.showConfirmDialog(this, form, "Reply to customer",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            reply = replyArea.getText().trim();
            if (!reply.isEmpty() && reply.length() <= 500) {
                break;
            }
            showError("Enter a reply of up to 500 characters.");
        }

        try {
            query.setResponse(reply);
            query.markResolved(account);   // sets the receiver, status RESOLVED and the resolve date
            workRequestDAO.update(query);
            showInfo("Your reply was sent. The sender will see it on their My Transfers tab.");
            loadQueries();
        } catch (SQLException e) {
            showError("The reply could not be sent.\n" + e.getMessage());
        }
    }

    // ================================================================ helpers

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