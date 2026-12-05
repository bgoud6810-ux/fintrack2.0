# FinTrack — Smart Banking & Digital Payment Simulator

**Pay Smart. Spend Wise. Stay Secure.**

FinTrack is a banking and digital-payment simulator built on **Java 26 + MySQL 8**. It ships two interfaces over the same domain model and database:

| Interface | Entry point | Purpose |
|---|---|---|
| **Web app** (recommended) | `start-web.bat` → `http://127.0.0.1:8080` | Responsive browser banking: registration, login, deposits, withdrawals, transfers, payment requests, spending limits, analytics, security settings |
| **Desktop app** | `run.bat` | Original Java Swing client (3-section dashboard, receipts, charts) |

> This is a simulator. No real money moves and no external payment provider is contacted.

---

## 1. Project layout

```
New folder/
├── src/fintrack/
│   ├── Main.java                 # Swing entry point
│   ├── model/                    # User, Account, Transaction, PaymentRequest, ...
│   ├── dao/                      # DAO interfaces + in-memory store
│   │   └── jdbc/                 # MySQL DAOs
│   ├── service/                  # Auth, Registration, Account, Transaction,
│   │                             # SpendingAlert, Analytics, Budget, Security
│   ├── web/                      # Web server, JSON, sessions, banking service
│   ├── ui/                       # Swing screens
│   └── util/                     # DatabaseConnection, PasswordSecurityUtil, ...
├── web/                          # Browser client (index.html, app.js, styles.css)
├── database/
│   ├── schema.sql                # Canonical, non-destructive DDL
│   └── seed.sql                  # Optional demo rows
├── lib/mysql-connector-j-9.7.0.jar
├── bin/                          # Compiled classes
├── start-web.bat / start-web.ps1 # Secure web launcher (masked prompt + DB pre-check)
├── seed-demo.bat / seed-demo.ps1 # Repeatable 25-member MySQL demo seeder & safe reset
├── verify-p1.bat / verify-p1.ps1 # Live MySQL P1 verification
├── verify-web.bat / verify-web.ps1 # Live web registration verification
├── verify-full.bat / verify-full.ps1 # Live end-to-end banking verification
├── DEMO_GUIDE.md / DEMO_DATA_REPORT.md # 25-member demo walkthrough & integrity report
├── logs/                         # Safe server diagnostics (db-errors.log)
├── run.bat                       # Desktop launcher
└── .env.example                  # Configuration template
```

---

## 2. Requirements

- **JDK 26** (`C:\Program Files\Java\jdk-26.0.2`) — adjust the path in `start-web.ps1` if needed.
- **MySQL 8.0.16+** running on `localhost:3306`.
- Database `fintrack_new` created from `database/schema.sql`.
- MySQL Connector/J 9.7.0 (bundled in `lib/`).
- Windows PowerShell 5.1+.

---

## 3. Database

### Create / verify the schema

The schema script is **non-destructive** — it uses `CREATE DATABASE IF NOT EXISTS` and `CREATE TABLE IF NOT EXISTS` only. It contains no `DROP`, `TRUNCATE`, or `DELETE`.

```powershell
mysql -u root -p < database\schema.sql
```

Key tables: `users`, `accounts`, `transactions`, `auth_sessions`, `security_state`, `payment_requests`, `verification_grants`, `security_events`, `spending_limits`, `contacts`, `chat_messages`, `budgets`, `spending_alerts`.

**Migrations:** none are required for this release. `spending_alerts` and the full transaction enum (`EXPENSE`, `TRANSFER`, `RECEIVED`, `DEPOSIT`, `WITHDRAWAL`, `PAYMENT_REQUEST`) already exist in `schema.sql`.

### Transaction type mapping

`JdbcTransactionDao` now writes the faithful type: `EXPENSE`, `RECEIVED`, `TRANSFER`, `DEPOSIT`, `WITHDRAWAL`. When reading, `PAYMENT_REQUEST` is surfaced as `TRANSFER` because the domain enum has no separate value; **direction** (money in / out) is derived from which side of the row the authenticated account occupies. This preserves meaning without a schema change.

---

## 4. Configuration

Credentials are **never hardcoded** and **never committed**. FinTrack reads:

| Variable | Required | Default | Meaning |
|---|---|---|---|
| `FINTRACK_DB_USER` | no | `root` | MySQL user |
| `FINTRACK_DB_PASSWORD` | **yes** for MySQL | — | MySQL password; empty passwords are refused |
| `FINTRACK_DB_URL` | no | `jdbc:mysql://localhost:3306/fintrack_new?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC` | JDBC URL |
| `FINTRACK_WEB_HOST` | no | `127.0.0.1` | Web bind address |
| `FINTRACK_WEB_PORT` | no | `8080` | Web port |
| `FINTRACK_WEB_ROOT` | no | `<project>\web` | Static asset directory |

Equivalent JVM properties: `-Dfintrack.db.user`, `-Dfintrack.db.password`, `-Dfintrack.db.url`, `-Dfintrack.web.root`.

`start-web.bat`, `verify-p1.bat`, and the PowerShell launchers prompt for the password with a **masked** field and keep it only in the process environment. See `.env.example`.

---

## 5. Build

```powershell
cd "C:\Users\Mahinder\OneDrive\Desktop\New folder"
$src = Get-ChildItem src -Recurse -Filter *.java | ForEach-Object { '"' + ($_.FullName -replace '\\','/') + '"' }
$src | Set-Content -Encoding ascii "$env:TEMP\fintrack-sources.txt"
& "C:\Program Files\Java\jdk-26.0.2\bin\javac.exe" -encoding UTF-8 `
    -cp "lib\mysql-connector-j-9.7.0.jar" -d bin "@$env:TEMP\fintrack-sources.txt"
```

`start-web.ps1` performs this compilation automatically before launching.

---

## 6. Run the web application

```text
start-web.bat
```

1. Prompts for the MySQL password (masked, never echoed or written to disk).
2. Compiles all sources into `bin/`.
3. Starts the server and opens the browser.

**Local URL:** `http://127.0.0.1:8080`

Manual launch (password already in the environment):

```powershell
$env:FINTRACK_DB_USER     = "root"
$env:FINTRACK_DB_PASSWORD = "<your password>"
$env:FINTRACK_DB_URL      = "jdbc:mysql://localhost:3306/fintrack_new?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
java -cp "bin;lib\mysql-connector-j-9.7.0.jar" fintrack.web.WebServer
```

### Pages

| Route | Purpose |
|---|---|
| `/` | Landing page |
| `/register` | Create an account |
| `/login` | Sign in |
| `/app/dashboard` | Balance, deposit/withdrawal/transfer totals, quick actions, recent activity |
| `/app/account` | Account details |
| `/app/deposit` | Add money (idempotency-protected) |
| `/app/withdraw` | Withdraw money (password required) |
| `/app/send` | Send money (password required) |
| `/app/transactions` | Full history, search, filters, sorting, CSV export |
| `/app/transactions/:id` | Transaction detail |
| `/app/requests` | Payment requests (create / accept / reject / cancel) |
| `/app/contacts` | Saved recipients (add / remove / quick send / chat) |
| `/app/chat` | Peer messaging & in-chat payment requests |
| `/app/limits` | Daily / weekly / monthly limits & persisted threshold alerts |
| `/app/budgets` | Monthly category budgets & real usage tracking |
| `/app/analytics` | Income, expenses, categories, 7-day daily & 6-month trend |
| `/app/security` | Change password, session info |
| `/app/profile` | Update profile |
| `/app/settings` | Account preferences & security overview |

### API

All responses are JSON. Authenticated routes require the `FT_SESSION` HttpOnly cookie. State-changing routes also require the `X-FinTrack-CSRF: 1` header (the bundled client sends it automatically).

```
GET    /api/health
GET    /api/session
POST   /api/auth/register
POST   /api/auth/login
POST   /api/auth/logout
GET    /api/me
PATCH  /api/me
POST   /api/me/password
GET    /api/account
POST   /api/account/deposit
POST   /api/account/withdraw
POST   /api/transfers
GET    /api/transactions
GET    /api/transactions/{id}
GET    /api/payment-requests
POST   /api/payment-requests
POST   /api/payment-requests/{id}/accept
POST   /api/payment-requests/{id}/reject
GET    /api/limits
PUT    /api/limits
DELETE /api/limits/{type}
GET    /api/budgets
PUT    /api/budgets
DELETE /api/budgets/{id}
GET    /api/contacts
POST   /api/contacts
DELETE /api/contacts/{id}
GET    /api/chat
GET    /api/chat/{peerUserId}
POST   /api/chat/{peerUserId}
POST   /api/chat/messages/{id}/pay
POST   /api/chat/messages/{id}/cancel
GET    /api/analytics
```

Transfers and payment requests resolve the counterparty by **account number, email
address or phone number** — never by display name. Names are ambiguous and would
allow account enumeration, so the UI rejects them before submitting. Phone
numbers may be entered with spaces, dashes, brackets or a leading `+`; the
server compares them on digits.

---

## 7. Run the desktop application

```text
run.bat
```

- Without `FINTRACK_DB_PASSWORD`, the desktop uses its in-memory demo store for registration, login, and dashboard data so the demo stays self-consistent.
- With `FINTRACK_DB_PASSWORD`, desktop login (`LoginFrame`), registration (`SignUpFrame`), and the Swing dashboard (`MainFrame`) all connect to MySQL (`fintrack_new`) using the shared JDBC DAOs (`JdbcUserDao`, `JdbcAccountDao`, `JdbcTransactionDao`, `JdbcContactDao`, `JdbcChatDao`, `JdbcBudgetDao`, `JdbcSpendingLimitDao`, `JdbcSecurityStateDao`).

---

## 8. Live MySQL verification (P1)

```text
verify-p1.bat
```

Runs `fintrack.test.P1LiveVerify` against the real `fintrack_new` database. It:

- connects with the supplied credentials and verifies the catalog,
- registers a unique synthetic user and checks the persisted rows,
- verifies the PBKDF2 hash/salt format,
- tests correct password, wrong password, duplicate email, `BLOCKED`, `INACTIVE`, logout and reconnect persistence,
- deletes only its own synthetic user/account and dependent rows,
- writes `P1_LIVE_REPORT.txt` and exits `0` only if every check passes.

The script never prints or stores the password.

### 8b. Live web registration verification

```text
verify-web.bat
```

Runs `fintrack.test.WebRegistrationLiveTest`. It starts the real web server on an
ephemeral port and drives it over real HTTP with the same requests the browser
makes:

- `POST /api/auth/register` → `201`, user and account rows verified in MySQL,
- duplicate email → `409` with a safe message and no SQL text,
- `POST /api/auth/login` → `200` with an `HttpOnly` session cookie,
- `GET /api/me` with that cookie → the registered email and account number,
- wrong password → `401`,
- user + account still present through a brand-new JDBC connection,
- redaction checks (`password=…`, `'user'@'host'`, JDBC userinfo),
- removes only its own synthetic user/account and dependent rows.

It writes `WEB_REGISTRATION_REPORT.txt` and exits `0` only when every check passes.

---

## 9. Security model

- **Passwords:** PBKDF2-HMAC-SHA256, 600,000 iterations, 32-byte random salt, Base64 hash. Plaintext is never stored.
- **Account status:** `BLOCKED` and `INACTIVE` are rejected in `AuthService` before password verification.
- **Lockout:** 3 failed attempts → 5-minute lock, persisted in `security_state` with an atomic upsert.
- **Sessions (web):** 256-bit `SecureRandom` tokens in `HttpOnly; SameSite=Strict` cookies, 30-minute idle expiry, SHA-256 token hash persisted in `auth_sessions` when MySQL is configured so valid sessions survive server restarts.
- **Audit trail & alerts:** Security events (`LOGIN_AUTHENTICATION`, `PASSWORD_CHANGE`, `WITHDRAWAL_AUTHORIZATION`, `TRANSFER_AUTHORIZATION`, `PAYMENT_REQUEST_SETTLEMENT`, `CHAT_PAYMENT_SETTLEMENT`) persist to `security_events`; spending-limit threshold warnings (50/80/100/>100%) persist to `spending_alerts`.
- **CSRF:** custom header required on every non-GET API call.
- **SQL injection:** prepared statements throughout; no string-concatenated user input.
- **Authorization:** every account/transaction/request/budget/contact/chat read and write is scoped to the authenticated user. Payment requests can only be accepted by the intended payer.
- **Money movement:** single JDBC transaction with `SELECT ... FOR UPDATE`, deterministic lock ordering, and idempotency keys — balances and ledger rows cannot diverge, and retries cannot double-charge.
- **Input validation:** server-side amount bounds, two-decimal limit, positive-amount checks, password confirmation on withdrawals/transfers/settlements.
- **Error handling:** safe client messages; SQL text, connection strings and credentials are never sent to the browser. Database failures are logged to stderr and `logs/db-errors.log` with a safe category (`access_denied`, `connection_unreachable`, `missing_table`, …), the SQLState and vendor code — never the password, the JDBC userinfo or a user's personal data.
- **Fail-fast launcher:** `start-web.ps1` validates the credentials (via `fintrack.util.DbCheck`) before serving traffic, so a wrong password is reported immediately and can be re-entered instead of surfacing later as a failed registration.
- **Headers:** `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `Content-Security-Policy`, restrictive `Permissions-Policy`.

---

## 10. Tests

Run a suite directly:

```powershell
java -cp "bin;lib\mysql-connector-j-9.7.0.jar" fintrack.test.WebApiTest
```

| Suite | Covers | Result |
|---|---|---|
| `FinTrackTestSuite` | Model/DAO/service unit tests | 13 / 13 |
| `JdbcPhase2ATestSuite` | JDBC mapping and persistence logic | 13 / 13 |
| `JdbcPhase2DTestSuite` | Security & session JDBC flows | 18 / 18 |
| `JdbcPhase2ETestSuite` | Financial, contact, chat & budget JDBC DAOs | 20 / 20 |
| `MockJdbcVerificationTest` | DAO column mapping with mocks | 4 / 4 |
| `MockControlledJdbcTest` | Controlled JDBC edge cases | 3 / 3 |
| `RegistrationTest` | Registration validation and hashing | 20 / 20 |
| `WebApiTest` | HTTP routing, CSRF, auth guards, sessions, static assets, headers | 20 / 20 |
| `DemoDataSeederTest` | 25-member dataset integrity, reconciliation, categories, reset guard | 9 / 9 |
| **Total** | | **120 / 120** |

Tests that need a live database (`verify-p1.bat`, `verify-web.bat`, `verify-full.bat`) are **not** part of the automated offline total; run those scripts interactively with your masked MySQL password.

---

## 11. Deployment notes

The server is a plain JDK `HttpServer` with the frontend served from `web/`. For a public deployment:

1. Put a TLS-terminating reverse proxy (nginx, Caddy, IIS ARR) in front of the app and forward to `127.0.0.1:8080`.
2. Set `FINTRACK_WEB_HOST=127.0.0.1` and inject `FINTRACK_DB_*` through the host's secret manager — never commit them.
3. Add `Secure` and (behind HTTPS) `__Host-` cookie attributes in `WebUtil.sessionCookie` if you terminate TLS at the proxy; the current cookie is `HttpOnly; SameSite=Strict` without `Secure` for local HTTP.
4. Run **one** application instance: web sessions are held in memory. Horizontal scaling requires a shared session store.
5. Set `serverTimezone=UTC` (default) and keep the MySQL clock consistent.

Public hosting has **not** been performed: no hosting credentials, domain, or deployment authorization was provided. The verified URL is local only.

---

## 12. Known limitations

1. **Historical live MySQL runs:** `P1_LIVE_REPORT.txt` (65/65) and `WEB_REGISTRATION_REPORT.txt` (38/38) passed on MySQL 8.0.46. Run `verify-full.bat` to execute the expanded live banking end-to-end suite (`FullBankingLiveTest`) interactively.
2. **In-memory fallback without credentials:** When `FINTRACK_DB_PASSWORD` is unset, desktop Swing falls back to `InMemoryDataStore` demo data, and web routes requiring MySQL fail safely with HTTP 503.
3. **Deposits/withdrawals are simulated** ledger entries; no external payment rail is integrated.
4. **No email/SMS verification**, password-reset email, or 2FA.
5. **Analytics categories** are classified by `TransactionCategoryClassifier` across all 11 domain categories (based on transaction type and description) without altering the MySQL table schema.
6. **One web server instance per host** — in-memory session cache sits in front of `auth_sessions`.

---

## 13. Troubleshooting

| Symptom | Fix |
|---|---|
| `Database password not configured` | Run `start-web.bat` / `verify-p1.bat`, or export `FINTRACK_DB_PASSWORD` |
| `Access denied for user 'root'` | The password is wrong; rerun the launcher and re-enter it |
| Registration shows "We couldn't reach the banking database" | The server has no working MySQL connection. Check `logs/db-errors.log` for the category, then rerun `start-web.bat` (it now validates the password first) |
| `Communications link failure` | Start the MySQL80 service and confirm port 3306 |
| `Unknown database 'fintrack_new'` | Apply `database\schema.sql` |
| Browser shows stale UI | Assets are served `no-cache`; hard-refresh once |
| Port 8080 in use | Set `FINTRACK_WEB_PORT` to another port before starting |
