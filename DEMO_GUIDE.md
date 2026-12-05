# FinTrack — 25-Member College Project Demonstration Guide

**Project:** FinTrack — Smart Banking & Digital Payment Simulator  
**Application URL:** `http://127.0.0.1:8080`  
**Database:** MySQL 8 (`fintrack_new`)

---

## 1. How to Seed Demo Data & Start FinTrack

Run the commands below from the project root (`C:\Users\Mahinder\OneDrive\Desktop\New folder`). All launchers prompt securely for your MySQL password with masked input (never stored or echoed).

### Step A — Populate the 25 Demo Members & Histories (Repeatable & Idempotent)
```bat
seed-demo.bat
```
- Registers all 25 fictional members via `RegistrationService` (PBKDF2-HMAC-SHA256, 600,000 iterations) if missing.
- Inserts ~600 realistic transactions across 58 days (deposits, categorized expenses, withdrawals, and 75 atomic P2P transfers), plus budgets, spending limits/alerts, contacts, payment requests, and chat messages.
- Re-running `seed-demo.bat` is safe and skips any already-seeded records (`idempotency_key` prefix `demo25-`).

### Step B — Start the Web Application
```bat
start-web.bat
```
- Compiles the project, verifies MySQL connectivity, launches `fintrack.web.WebServer` on `http://127.0.0.1:8080`, and opens your browser automatically.

*(Optional)* Launch the Swing Desktop client sharing the same MySQL database:
```bat
run.bat
```

---

## 2. Demo Login Credentials

All 25 demo members use PBKDF2-HMAC-SHA256 password hashing with the following shared demonstration password:

- **Demo Password (all 25 accounts):** `FinTrack@2026`
- **Primary Presenter Account (Recommended):** `aarav.sharma@demo.fintrack.in` / `FinTrack@2026`
- **Secondary Peer Accounts (for multi-user / incognito demo):** `rahul.verma@demo.fintrack.in`, `ananya.reddy@demo.fintrack.in`, `priya.nair@demo.fintrack.in`

---

## 3. All 25 Demo Members & Identifiers

Account numbers follow the application's `"FT" + epochMillis` rule (assigned dynamically on creation by `RegistrationService`) and are immediately searchable/copyable inside **Members Directory** (`/app/members`) and **Account** (`/app/account`).

| # | Full Name | Demo Login Email | Phone Number | Opening Deposit (₹) |
| :---: | :--- | :--- | :--- | :---: |
| 1 | Aarav Sharma | `aarav.sharma@demo.fintrack.in` | `9100000001` | ₹18,500.00 |
| 2 | Ananya Reddy | `ananya.reddy@demo.fintrack.in` | `9100000002` | ₹24,750.00 |
| 3 | Rahul Verma | `rahul.verma@demo.fintrack.in` | `9100000003` | ₹31,200.00 |
| 4 | Priya Nair | `priya.nair@demo.fintrack.in` | `9100000004` | ₹42,500.00 |
| 5 | Arjun Mehta | `arjun.mehta@demo.fintrack.in` | `9100000005` | ₹56,000.00 |
| 6 | Sneha Kapoor | `sneha.kapoor@demo.fintrack.in` | `9100000006` | ₹12,500.00 |
| 7 | Karthik Rao | `karthik.rao@demo.fintrack.in` | `9100000007` | ₹64,800.00 |
| 8 | Divya Iyer | `divya.iyer@demo.fintrack.in` | `9100000008` | ₹29,400.00 |
| 9 | Rohit Kumar | `rohit.kumar@demo.fintrack.in` | `9100000009` | ₹78,500.00 |
| 10 | Neha Patel | `neha.patel@demo.fintrack.in` | `9100000010` | ₹19,750.00 |
| 11 | Aditya Singh | `aditya.singh@demo.fintrack.in` | `9100000011` | ₹48,200.00 |
| 12 | Pooja Das | `pooja.das@demo.fintrack.in` | `9100000012` | ₹36,500.00 |
| 13 | Vikram Joshi | `vikram.joshi@demo.fintrack.in` | `9100000013` | ₹85,000.00 |
| 14 | Kavya Menon | `kavya.menon@demo.fintrack.in` | `9100000014` | ₹22,300.00 |
| 15 | Rohan Gupta | `rohan.gupta@demo.fintrack.in` | `9100000015` | ₹61,400.00 |
| 16 | Meera Shah | `meera.shah@demo.fintrack.in` | `9100000016` | ₹15,800.00 |
| 17 | Sandeep Rao | `sandeep.rao@demo.fintrack.in` | `9100000017` | ₹52,900.00 |
| 18 | Ishita Bose | `ishita.bose@demo.fintrack.in` | `9100000018` | ₹39,100.00 |
| 19 | Varun Malhotra | `varun.malhotra@demo.fintrack.in` | `9100000019` | ₹92,500.00 |
| 20 | Nisha Reddy | `nisha.reddy@demo.fintrack.in` | `9100000020` | ₹26,800.00 |
| 21 | Akash Jain | `akash.jain@demo.fintrack.in` | `9100000021` | ₹44,600.00 |
| 22 | Tanvi Kulkarni | `tanvi.kulkarni@demo.fintrack.in` | `9100000022` | ₹33,900.00 |
| 23 | Manish Yadav | `manish.yadav@demo.fintrack.in` | `9100000023` | ₹71,200.00 |
| 24 | Aditi Choudhary | `aditi.choudhary@demo.fintrack.in` | `9100000024` | ₹21,400.00 |
| 25 | Sai Krishna | `sai.krishna@demo.fintrack.in` | `9100000025` | ₹58,300.00 |

---

## 4. Account Identifiers & Member Lookup

- Open **Members** (`/app/members`) in the sidebar to see the live count (`25 Demo members`) and search all 25 members by **name**, **account number**, **email**, or **phone**.
- Each member row includes a **Copy ID** button and direct **Send**, **Request**, and **Chat** links.
- For quick terminal verification of exact generated account numbers in MySQL:
  ```bat
  seed-demo.bat --verify
  ```

---

## 5. Step-by-Step Presentation Walkthrough

### A. Demonstrate Money Transfers (Atomic & Locked)
1. Sign in as **Aarav Sharma** (`aarav.sharma@demo.fintrack.in` / `FinTrack@2026`).
2. Note Aarav's starting balance on the **Dashboard**.
3. Open **Send money** (`/app/send`), select **Rahul Verma** from **Quick select FinTrack member** (or enter `rahul.verma@demo.fintrack.in` / `9100000003`), enter `₹500.00`, add a note (`Demo presentation transfer`), confirm with `FinTrack@2026`, and submit.
4. Show the generated `FTX-...` receipt modal and updated balance.
5. Sign out (or open a Private/Incognito window), sign in as **Rahul Verma** (`rahul.verma@demo.fintrack.in`), and show the incoming transfer credited to his balance and recorded in **Transactions** as `Aarav Sharma → Rahul Verma`.

### B. Demonstrate Deposits & Withdrawals
1. Open **Add money** (`/app/deposit`), choose `UPI`, deposit `₹2,000.00`, and show the updated balance + `FTX-...` receipt.
2. Open **Withdraw** (`/app/withdraw`), enter an amount exceeding your balance to demonstrate server-side insufficient-balance protection (`422`), then enter `₹1,000.00` with password `FinTrack@2026` to record a clean `WITHDRAWAL`.

### C. Demonstrate Transaction History & Categories
1. Open **Transactions** (`/app/transactions`).
2. Filter by **Direction** (`Money in` / `Money out`), **Type** (`Deposits`, `Expenses`, `Withdrawals`, `Transfers`), and **Category** (`Food & Dining`, `Transport & Fuel`, `Shopping & Retail`, `Bills & Utilities`, `Entertainment & Movies`, `Education & Courses`, `Personal Care`).
3. Click any transfer (e.g., `Aarav Sharma → Rahul Verma`, `₹2,500.00`) to inspect the receipt detail page showing **Sender Name & Account Number**, **Receiver Name & Account Number**, **Category**, and **Reference**.
4. Click **Export CSV** to demonstrate formula-safe CSV reporting.

### D. Explain Budgets, Spending Limits, Payment Requests, Chat & Analytics
- **Budgets (`/app/budgets`):** Show real category allocations computed against current-month MySQL expenses — including members **below budget** (green), **near threshold** (amber), and **exceeded** (red).
- **Spending Limits (`/app/limits`):** Show `DAILY`, `WEEKLY`, and `MONTHLY` progress bars alongside persisted threshold **Alert history** (`spending_alerts`).
- **Analytics (`/app/analytics`):** Show total **Income**, **Expenses**, **Net Movement**, **6-Month Spending Trend**, **Category Distribution**, and **Past 7 Days Daily Spending**.
- **Payment Requests (`/app/requests`) & Chat (`/app/chat`):** Accept a pending request from Ananya (`₹650.00`) or settle an in-chat payment request (`₹420.00`) atomically.

---

## 6. Expected Demonstration Results
- Zero negative balances across all 25 accounts (`accounts.balance == SUM(IN) - SUM(OUT)`).
- Pre-seeded spotlight P2P transfers present (`Aarav → Rahul ₹2,500`, `Priya → Sneha ₹1,200`, `Karthik → Arjun ₹3,000`, `Divya → Neha ₹750`, `Rohit → Aditya ₹5,000`).
- Live transfers, deposits, withdrawals, budgets, alerts, and chat payments persist immediately across page reloads and server restarts (via `auth_sessions`).

---

## 7. Safe Demo-Only Reset

To remove **only** the 25 `@demo.fintrack.in` demo members and their generated transactions/budgets/limits/alerts/contacts/chats/requests — while **preserving all personal/real user accounts** (`alex@fintrack.com`, etc.):

```bat
seed-demo.bat --reset --confirm-demo-reset
```
Or run `seed-demo.bat --reset` and type `RESET DEMO` when prompted. To repopulate fresh demo data afterward, run `seed-demo.bat`.
