package com.alpay.remittance.model.role;

import com.alpay.remittance.model.ecosystem.EcoSystem;
import com.alpay.remittance.model.enterprise.Enterprise;
import com.alpay.remittance.model.organization.Organization;
import com.alpay.remittance.model.user.UserAccount;
import com.alpay.remittance.ui.SystemAdminWorkAreaPanel;
import javax.swing.JPanel;

public class SystemAdminRole extends Role {

    @Override
    public JPanel createWorkArea(UserAccount account, Organization org,
                                 Enterprise enterprise, EcoSystem system) {
        return new SystemAdminWorkAreaPanel(account);
    }

    @Override
    public String toString() {
        return "System Admin";
    }
}