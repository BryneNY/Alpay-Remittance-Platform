package com.alpay.remittance.model.role;

import com.alpay.remittance.model.ecosystem.EcoSystem;
import com.alpay.remittance.model.enterprise.Enterprise;
import com.alpay.remittance.model.organization.Organization;
import com.alpay.remittance.model.user.UserAccount;
import com.alpay.remittance.ui.BankOfficerWorkAreaPanel;
import javax.swing.JPanel;

public class BankOfficerRole extends Role {

    @Override
    public JPanel createWorkArea(UserAccount account, Organization org,
                                 Enterprise enterprise, EcoSystem system) {
        return new BankOfficerWorkAreaPanel(account);
    }

    @Override
    public String toString() {
        return "Bank Officer";
    }
}