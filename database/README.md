# FinTrack Database Foundation (P0)

Canonical MySQL 8.0+ schema and demo data for the `fintrack_new` database.

## Files

| File | Purpose |
| --- | --- |
| `schema.sql` | Creates `fintrack_new` and all 13 tables. Non-destructive DDL. |
| `seed.sql` | Inserts safe demo data. Demo password for every user: `password123`. |
| `../.env.example` | Database configuration template (no real credentials). |

## Tables

`users`, `accounts`, `transactions`, `auth_sessions`, `security_state`,
`security_events`, `verification_grants`, `payment_requests`,
`spending_limits`, `contacts`, `chat_messages`, `budgets`, `spending_alerts`.

All primary and foreign keys are signed `BIGINT`, matching `IdConverter` and
the existing JDBC DAOs.

## Setup

Run these against a MySQL 8.0.16+ server (CHECK constraints are enforced from
that version). `schema.sql` never drops or truncates anything; `seed.sql` only
creates/refreshes the fixed demo rows.

```powershell
# 1. Create the application user (run as an admin account, once).
mysql -u root -p -e "CREATE USER IF NOT EXISTS 'fintrack_app'@'localhost' IDENTIFIED BY 'replace-with-a-strong-password'; GRANT SELECT, INSERT, UPDATE, DELETE ON fintrack_new.* TO 'fintrack_app'@'localhost'; FLUSH PRIVILEGES;"

# 2. Create the schema.
mysql -u root -p < database/schema.sql

# 3. Load demo data (fresh demo database only).
mysql -u root -p < database/seed.sql
```

On Windows, if `mysql` is not on `PATH`, use the full client path (for example
`C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe`).

## Configure the application

Set environment variables before launching FinTrack (see `.env.example`):

```powershell
$env:FINTRACK_DB_USER     = "fintrack_app"
$env:FINTRACK_DB_PASSWORD = "replace-with-a-strong-password"
$env:FINTRACK_DB_URL      = "jdbc:mysql://localhost:3306/fintrack_new?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
```

## Notes and known P1 items

- `schema.sql` widens `transactions.transaction_type` to include `EXPENSE` and
  `RECEIVED` because `JdbcTransactionDao` already maps those values on read.
  Writes still collapse them to `TRANSFER`, which is a P1 DAO fix.
- The seed inserts `EXPENSE` / `RECEIVED` rows so the demo ledger round-trips
  with full domain meaning.
- `users` has no `payment_id` column. `JdbcUserDao.findByPaymentId()` currently
  delegates to `findByEmail()`, while `Contact.paymentId` values omit the
  `.com` suffix. Reconciling this is a P1 task.
- Budgets are seeded for the **current** month. The in-memory fixture uses the
  hardcoded period `2026-11`; change the `DATE_FORMAT(...)` expression in
  `seed.sql` for exact parity.
- `spending_alerts`, `security_state`, and `verification_grants` are created
  but intentionally left empty; they are populated by runtime services.
- Live MySQL execution was not performed in the P0 environment. The scripts
  were validated statically against every JDBC DAO and model.
