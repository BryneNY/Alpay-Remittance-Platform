# Alpay Remittance Platform

A Java Swing desktop application that connects a Canadian money transfer operator (MTO), Alpay and a Ghanaian partner bank on one shared platform, so that remittances from Canada to Ghana can be verified, screened, settled, paid out and reconciled through tracked work requests.

**Course:** INFO 5100 - Application Engineering & Development

**Student:** Bryne Abeiku Nyame

**Institution:** Northeastern University, Toronto

---

## Problem Statement

Sending money from Canada to Ghana involves three separate companies: a money transfer operator (MTO) that collects the sender's money in Canada, Alpay, a Ghanaian payment service provider, and a partner bank that converts the funds into cedis. Because these companies communicate through emails, spreadsheets and separate systems, transfers are delayed, senders can't track their money, queries are slow to resolve, and records often don't match.

This project builds a shared platform, operated by Alpay, where each step is handled as a tracked work request. Alpay sits at the centre: it receives payment instructions from the MTO, screens each transaction for fraud and compliance, sends settlement requests to the partner bank, credits mobile money wallets directly, resolves sender queries, and reconciles records with the MTO. The bank completes bank account payouts.

No company can complete a transfer alone: the MTO collects funds but can't pay out in Ghana, Alpay connects and controls the whole process but depends on the MTO for funds and the bank for currency conversion, and the bank converts currency but has no link to senders in Canada.

---

## Ecosystem Structure

**Networks:** Canada, Ghana

| Network | Enterprise | Organization | Role |
|---|---|---|---|
| Canada | MTO Canada | Customer Operations | MTO Officer |
| Ghana | Alpay | Compliance and Risk | Compliance Officer |
| Ghana | Alpay | Customer Service | Customer Agent |
| Ghana | Partner Bank Ghana | Settlement and Payouts | Bank Officer |

**Other roles**

- **Sender:** a customer of the MTO who sends money to a beneficiary in Ghana
- **Enterprise Admin:** one per enterprise; manages its staff accounts and organizations
- **System Admin:** manages the whole platform, its enterprises and their admins

---

## Work Requests

| # | Work Request | From | To | Type |
|---|---|---|---|---|
| 1 | Transfer Request | Sender | MTO Officer (MTO Customer Operations) | Within enterprise |
| 2 | Payment Instruction | MTO Officer | Compliance Officer (Alpay Compliance and Risk) | **Between enterprises** |
| 3 | Settlement Request | Compliance Officer | Bank Officer (Partner Bank Settlement and Payouts) | **Between enterprises** |
| 4 | Customer Query | Sender (MTO customer) | Customer Agent (Alpay Customer Service) | **Between enterprises** |

Further state-changing functions include beneficiary CRUD, MoMo wallet and bank account payouts, the reconciliation report, staff and enterprise management, and the System Admin's data visualization dashboard.

---

## How a Transfer Works

1. **Initiation:** the Sender enters the amount and chooses a beneficiary, paid by MoMo wallet or bank account. A live quote shows the fee, exchange rate and cedi amount. Submitting creates a **Transfer Request** in the MTO's queue.
2. **Verification:** the MTO Officer confirms KYC, sanctions screening and payment, then approves or rejects. Approval sends a **Payment Instruction** to Alpay.
3. **Screening:** Alpay's Compliance Officer verifies the beneficiary and screens for fraud and AML, then approves or rejects. Approval sends a **Settlement Request** to the Partner Bank.
4. **Settlement:** the Bank Officer confirms the funds arrived in the nostro account and records the conversion to cedis.
5. **Payout:** MoMo transfers are credited by Alpay's Compliance Officer; bank-account transfers are credited by the Bank Officer.
6. **Reconciliation:** the MTO Officer or Compliance Officer checks the reconciliation report, which flags mismatched amounts and stuck transfers, and marks matching paid transfers as reconciled.

**Transfer status:** Submitted → MTO Approved → Alpay Approved → Settled → Paid → Reconciled (Rejected is possible at each approval step)

At any point, the Sender can ask about a transfer. The Customer Agent sees the transfer's live status and its full history across the three enterprises, and replies.

---

## Features by Role

| Role | Login | What they can do |
|---|---|---|
| Sender | `sender1` | Manage beneficiaries (full CRUD); send money with a live quote; track transfers; ask Alpay questions and read replies |
| MTO Officer | `mto_officer` | Approve transfers after compliance checks, or reject with a reason; reconciliation report |
| Compliance Officer | `compliance_officer` | Screen and approve or reject payment instructions; credit MoMo wallets; reconciliation report |
| Customer Agent | `customer_agent` | View customer queries with each transfer's status and history; reply |
| Bank Officer | `bank_officer` | Settle funds and convert to cedis, or reject; credit bank accounts |
| Enterprise Admin | `mto_admin`, `alpay_admin`, `bank_admin` | Staff accounts (full CRUD); add, rename and delete organizations |
| System Admin | `sysadmin` | Platform dashboard with a chart of transfers by status; enterprises (full CRUD); enterprise admins (full CRUD) |

All starter accounts use the password **`Password123`**. Passwords are stored as SHA-256 hashes.

---

## Use Case Diagram

![Use case diagram](docs/diagrams/use-case-diagram.png)

## Class Diagram

![Class diagram](docs/diagrams/class-diagram.png)

The class diagram is organized into five zones. Tags in curly braces under a class name show which enterprise it belongs to. The full list of classes, attributes, methods and relationships is in the [class diagram specification](docs/diagrams/class-diagram-spec.md).

1. **Ecosystem structure:** `EcoSystem` (a singleton) contains the Canada and Ghana `Network`s. Each network contains enterprises: the abstract `Enterprise` class has three subclasses, `MTOEnterprise`, `AlpayEnterprise` and `PartnerBankEnterprise`. Each enterprise contains organizations, and the abstract `Organization` class has four subclasses, one per department.
2. **Users and roles:** every `UserAccount` belongs to a `Person` and has exactly one `Role`. The abstract `Role` class has seven subclasses, each overriding `createWorkArea()` so that every user sees their own screen after logging in (polymorphism).
3. **Transfers and work requests:** a `Transfer` pays one `Beneficiary` by MoMo wallet or bank account and always has one `TransferStatus`. Each step is a `WorkRequest` (abstract) with four types: `TransferRequest`, `PaymentInstruction`, `SettlementRequest` and `CustomerQuery`. Requests are held in each organization's `WorkQueue`, and the `ReconciliationReport` checks transfers for mismatches and delays.
4. **Database layer:** the `CrudDAO` interface defines create, read, update and delete; six DAO classes implement it and use a single `DBConnection` (a singleton) to connect to MySQL.
5. **User interface:** `MainJFrame` handles login, each role opens its own work area panel, and the MTO Officer and Compliance Officer share the `ReconciliationReportPanel`.

**OOP concepts used:** abstract classes, inheritance, interfaces, polymorphism, encapsulation (private attributes) and the singleton pattern.

---

## Tech Stack

- Java 26, Swing, with the FlatLaf look and feel
- Maven (NetBeans project)
- MySQL 8.4, hosted in Docker
- JDBC with MySQL Connector/J 8.4.0
- MySQL Workbench (database viewer)

---

## Repository Structure

```
Alpay-Remittance-Platform/
├── AlpayRemittanceApp/          Java Maven project (open this folder in NetBeans)
│   ├── pom.xml
│   └── src/main/java/com/alpay/remittance/
│       ├── dao/                 CrudDAO, DBConnection and the six DAO classes
│       ├── model/               ecosystem, enterprise, organization, role, transfer, user, workqueue
│       └── ui/                  MainJFrame and the work area panels
├── database/
│   └── schema.sql               tables, constraints and starter data
├── docs/diagrams/               use case and class diagrams, class diagram specification
└── screenshots/
    ├── app/                     every screen of the running application
    └── crud/                    CRUD activity shown in MySQL Workbench
```

---

## Setup Instructions

### Prerequisites

- [Docker Desktop](https://www.docker.com/products/docker-desktop/)
- JDK 21 or newer (developed with JDK 26)
- Apache NetBeans (or any IDE that opens Maven projects)
- MySQL Workbench (optional, for viewing the data)

### 1. Start MySQL in Docker

```bash
docker run --name alpay-mysql -e MYSQL_ROOT_PASSWORD=AlpayRoot2026 -p 3307:3306 -v alpay-mysql-data:/var/lib/mysql -d mysql:8.4
```

This runs MySQL 8.4 in a container named `alpay-mysql`. Port **3307** on your computer maps to MySQL's port 3306 inside the container (3307 is used so it doesn't clash with any MySQL already installed locally). The volume `alpay-mysql-data` keeps the data when the container restarts.

Check it's running:

```bash
docker ps
```

If the container already exists but is stopped, start it with `docker start alpay-mysql`.

### 2. Create the database

From the repository folder, load the schema and starter data:

```bash
docker exec -i alpay-mysql mysql -uroot -pAlpayRoot2026 < database/schema.sql
```

Wait about 20 seconds after starting the container the first time before running this. To check the tables were created:

```bash
docker exec alpay-mysql mysql -uroot -pAlpayRoot2026 -e "USE alpay_remittance; SHOW TABLES;"
```

Running `schema.sql` again resets the database to its starter data.

### 3. Connect MySQL Workbench (optional)

Create a connection with host `127.0.0.1`, port `3307`, username `root` and password `AlpayRoot2026`.

### 4. Run the application

1. In NetBeans, choose **File › Open Project** and open the `AlpayRemittanceApp` folder.
2. Right-click the project › **Clean and Build**. Maven downloads the MySQL driver and FlatLaf.
3. Click **Run**. The main class is `com.alpay.remittance.ui.MainJFrame`.
4. Log in with any starter account, for example `sender1` / `Password123`.

The database connection settings are in `DBConnection.java`: `jdbc:mysql://localhost:3307/alpay_remittance`, user `root`. The password is for the local Docker database only.

### Suggested demo flow

1. `sender1`: send 150 CAD to Abena Asante (MoMo)
2. `mto_officer`: approve it
3. `compliance_officer`: approve it
4. `bank_officer`: settle it
5. `compliance_officer`: MoMo payouts › credit the wallet
6. `mto_officer`: Reconciliation › mark it reconciled
7. `sender1`: My Transfers shows **Reconciled**

---

## Screenshots

### Application screens

Screenshots of every screen and dialog of the running application are in [`screenshots/app`](screenshots/app), numbered in the order of the demo flow.

### CRUD operations in MySQL Workbench

Screenshots of create, read, update and delete operations, shown in MySQL Workbench, are in [`screenshots/crud`](screenshots/crud).

---

## Branches

Each feature was developed on its own branch and merged into `main` through a pull request:

`feature/project-setup`, `feature/model-classes`, `feature/dao-classes`, `feature/login-screen`, `feature/sender-screen`, `feature/mto-officer-screen`, `feature/compliance-officer-screen`, `feature/bank-officer-screen`, `feature/customer-agent-screen`, `feature/enterprise-admin-screen`, `feature/system-admin-screen`, `feature/reconciliation-report`, `feature/ui-polish`, `feature/documentation`
