-- ============================================================================
-- FINTRACK - SAFE DEMO SEED DATA (DATABASE: fintrack_new)
-- ----------------------------------------------------------------------------
-- RUN ORDER:
--   1. database/schema.sql
--   2. database/seed.sql   (this file)
--
-- SCOPE / SAFETY:
--   * DEMO ONLY. Run against a fresh `fintrack_new` database.
--   * Non-destructive: contains no DROP, TRUNCATE, or DELETE statements.
--   * Idempotent-ish: re-running refreshes the same demo rows through
--     ON DUPLICATE KEY UPDATE.
--   * The seed uses fixed primary keys (1..N). Do not run this on a database
--     that already holds real user data.
--
-- PASSWORDS:
--   Every demo user's password is: password123
--   Hashes are real PBKDF2WithHmacSHA256 / 600,000 iterations / 256-bit output
--   values generated with src/fintrack/util/PasswordSecurityUtil.java and a
--   random 32-byte salt. They were self-verified against verifyPassword()
--   before being embedded here. Plain-text passwords are never stored.
--
-- BUDGET PERIOD:
--   InMemoryDataStore hardcodes "2026-11". The SQL seed uses the CURRENT month
--   (YYYY-MM) so the Budget screen has data immediately after import.
--   Replace DATE_FORMAT(CURRENT_DATE, '%Y-%m') with a literal such as '2026-11'
--   if you need byte-for-byte parity with the in-memory fixture.
-- ============================================================================

SET NAMES utf8mb4;
SET time_zone = '+00:00';

USE fintrack_new;

-- ============================================================================
-- 1. USERS (password = password123)
-- ============================================================================
INSERT INTO users
    (user_id, full_name, email, phone, password_hash, password_salt,
     password_algorithm, password_iterations, account_status,
     password_changed_at, created_at)
VALUES
    (1, 'Alex Morgan',   'alex@fintrack.com',   '9876543210',
     'JZJ8dme7zmaVAckDt2KAdlO9+6l+NhMn8p4LQoBT/nw=',
     UNHEX('A44C5F4889C364684749E27A0C6EB10A0F37696FB495FEE43FDA8B8A6A54B02E'),
     'PBKDF2WithHmacSHA256', 600000, 'ACTIVE', NULL,
     DATE_SUB(NOW(), INTERVAL 3 MONTH)),

    (2, 'Priya Sharma',  'priya@fintrack.com',  '9876543211',
     'FqQGSU/uVv0L9TohocraoXl+z2SjMw1LsFdPlL2Zqn0=',
     UNHEX('79AA23DCEEE15798BF38BFF036CB20F80DA41D0D86254EA511CDC91899DDE0D5'),
     'PBKDF2WithHmacSHA256', 600000, 'ACTIVE', NULL,
     DATE_SUB(NOW(), INTERVAL 2 MONTH)),

    (3, 'Rahul Verma',   'rahul@fintrack.com',  '9876543212',
     'tWJELH3mTZd0tQcp4RVCHNh373cXgsQQ3L/GZ6VuOpU=',
     UNHEX('A856B9971E843FD45CE7EEA78BE9EB6A65B7920C4553EBE84BC5867C6D379458'),
     'PBKDF2WithHmacSHA256', 600000, 'ACTIVE', NULL,
     DATE_SUB(NOW(), INTERVAL 2 MONTH)),

    (4, 'Ananya Patel',  'ananya@fintrack.com', '9876543213',
     'n0SnDoh5d5MnSFkWGeXi4fYy40VhX3eo/SVvesMeYmM=',
     UNHEX('06AFD0AD34391BB142F317485E1CFC66711483CA872A4C86C8821844969CD250'),
     'PBKDF2WithHmacSHA256', 600000, 'ACTIVE', NULL,
     DATE_SUB(NOW(), INTERVAL 1 MONTH))
ON DUPLICATE KEY UPDATE
    full_name           = VALUES(full_name),
    email               = VALUES(email),
    phone               = VALUES(phone),
    password_hash       = VALUES(password_hash),
    password_salt       = VALUES(password_salt),
    password_algorithm  = VALUES(password_algorithm),
    password_iterations = VALUES(password_iterations),
    account_status      = VALUES(account_status),
    password_changed_at = VALUES(password_changed_at);

-- ============================================================================
-- 2. ACCOUNTS (one per user; account_number is the public identifier)
-- ============================================================================
INSERT INTO accounts
    (account_id, user_id, account_number, balance, currency, created_at)
VALUES
    (1, 1, 'FT-10001', 25000.00, 'INR', DATE_SUB(NOW(), INTERVAL 3 MONTH)),
    (2, 2, 'FT-10002', 12000.00, 'INR', DATE_SUB(NOW(), INTERVAL 2 MONTH)),
    (3, 3, 'FT-10003',  8500.00, 'INR', DATE_SUB(NOW(), INTERVAL 2 MONTH)),
    (4, 4, 'FT-10004', 15200.00, 'INR', DATE_SUB(NOW(), INTERVAL 1 MONTH))
ON DUPLICATE KEY UPDATE
    user_id        = VALUES(user_id),
    account_number = VALUES(account_number),
    balance        = VALUES(balance),
    currency       = VALUES(currency);

-- ============================================================================
-- 3. CONTACTS (Alex's address book)
-- ============================================================================
INSERT INTO contacts
    (contact_id, owner_user_id, contact_user_id, name,
     mobile_number, payment_id, avatar_color)
VALUES
    (1, 1, 2, 'Priya Sharma',  '9876543211', 'priya@fintrack',  '#6C5CE7'),
    (2, 1, 3, 'Rahul Verma',   '9876543212', 'rahul@fintrack',  '#00B894'),
    (3, 1, 4, 'Ananya Patel',  '9876543213', 'ananya@fintrack', '#FF7675')
ON DUPLICATE KEY UPDATE
    name          = VALUES(name),
    mobile_number = VALUES(mobile_number),
    payment_id    = VALUES(payment_id),
    avatar_color  = VALUES(avatar_color);

-- ============================================================================
-- 4. SPENDING LIMITS (Alex's account)
-- ============================================================================
INSERT INTO spending_limits
    (limit_id, account_id, period_type, limit_amount, updated_at)
VALUES
    (1, 1, 'DAILY',   2500.00, NOW()),
    (2, 1, 'WEEKLY', 10000.00, NOW()),
    (3, 1, 'MONTHLY', 30000.00, NOW())
ON DUPLICATE KEY UPDATE
    account_id   = VALUES(account_id),
    period_type  = VALUES(period_type),
    limit_amount = VALUES(limit_amount),
    updated_at   = VALUES(updated_at);

-- ============================================================================
-- 5. BUDGETS (Alex, current month)
-- ============================================================================
INSERT INTO budgets
    (budget_id, user_id, category, allocated_amount, period)
VALUES
    (1, 1, 'FOOD',          8000.00, DATE_FORMAT(CURRENT_DATE, '%Y-%m')),
    (2, 1, 'SHOPPING',      6000.00, DATE_FORMAT(CURRENT_DATE, '%Y-%m')),
    (3, 1, 'TRANSPORT',     3000.00, DATE_FORMAT(CURRENT_DATE, '%Y-%m')),
    (4, 1, 'BILLS',         5000.00, DATE_FORMAT(CURRENT_DATE, '%Y-%m')),
    (5, 1, 'ENTERTAINMENT', 4000.00, DATE_FORMAT(CURRENT_DATE, '%Y-%m'))
ON DUPLICATE KEY UPDATE
    user_id          = VALUES(user_id),
    category         = VALUES(category),
    allocated_amount = VALUES(allocated_amount),
    period           = VALUES(period);

-- ============================================================================
-- 6. TRANSACTIONS
--    EXPENSE / RECEIVED are supported by JdbcTransactionDao's read mapping.
--    DEPOSIT has no sender account; EXPENSE has no receiver account.
-- ============================================================================
INSERT INTO transactions
    (transaction_id, sender_account_id, receiver_account_id, transaction_type,
     amount, status, idempotency_key, description, created_at, completed_at)
VALUES
    (1, 1, NULL, 'EXPENSE',    450.00, 'SUCCESS', 'idemp-1',
     'Caramel Macchiato & Croissant', DATE_SUB(NOW(), INTERVAL 3 HOUR),
     DATE_SUB(NOW(), INTERVAL 3 HOUR)),

    (2, 1, NULL, 'EXPENSE',   1850.00, 'SUCCESS', 'idemp-2',
     'Wireless Earbuds', DATE_SUB(NOW(), INTERVAL 26 HOUR),
     DATE_SUB(NOW(), INTERVAL 26 HOUR)),

    (3, 1, NULL, 'EXPENSE',    320.00, 'SUCCESS', 'idemp-3',
     'Cab to Office', DATE_SUB(NOW(), INTERVAL 2 DAY),
     DATE_SUB(NOW(), INTERVAL 2 DAY)),

    (4, 1, NULL, 'EXPENSE',   1450.00, 'SUCCESS', 'idemp-4',
     'Monthly Power Bill', DATE_SUB(NOW(), INTERVAL 3 DAY),
     DATE_SUB(NOW(), INTERVAL 3 DAY)),

    (5, 1, NULL, 'EXPENSE',    680.00, 'SUCCESS', 'idemp-5',
     'Weekend Movie Tickets', DATE_SUB(NOW(), INTERVAL 4 DAY),
     DATE_SUB(NOW(), INTERVAL 4 DAY)),

    (6, 1, 2, 'TRANSFER',      500.00, 'SUCCESS', 'idemp-6',
     'Dinner split share', DATE_SUB(NOW(), INTERVAL 1 DAY),
     DATE_SUB(NOW(), INTERVAL 1 DAY)),

    (7, 3, 1, 'RECEIVED',     1200.00, 'SUCCESS', 'idemp-7',
     'Project lunch reimbursement', DATE_SUB(NOW(), INTERVAL 52 HOUR),
     DATE_SUB(NOW(), INTERVAL 52 HOUR)),

    (8, NULL, 1, 'DEPOSIT',  10000.00, 'SUCCESS', 'idemp-8',
     'Monthly Salary Transfer', DATE_SUB(NOW(), INTERVAL 5 DAY),
     DATE_SUB(NOW(), INTERVAL 5 DAY))
ON DUPLICATE KEY UPDATE
    sender_account_id   = VALUES(sender_account_id),
    receiver_account_id = VALUES(receiver_account_id),
    transaction_type    = VALUES(transaction_type),
    amount              = VALUES(amount),
    status              = VALUES(status),
    description         = VALUES(description),
    created_at          = VALUES(created_at),
    completed_at        = VALUES(completed_at);

-- ============================================================================
-- 7. AUTH SESSIONS
--    Token hash is a real SHA-256 hex of the demo token
--    "fintrack-demo-session-token-alex". The raw token is not stored.
-- ============================================================================
INSERT INTO auth_sessions
    (session_id, user_id, session_token_hash, device_label,
     created_at, last_activity, expires_at, revoked_at)
VALUES
    (1, 1, '06f06eaa2b98b8cb1d8eaa23b9064e1a7a7fc334b09d938115468c5484ef049f',
     'FinTrack Desktop Client (Windows)',
     DATE_SUB(NOW(), INTERVAL 2 HOUR), NOW(),
     DATE_ADD(NOW(), INTERVAL 8 HOUR), NULL)
ON DUPLICATE KEY UPDATE
    user_id            = VALUES(user_id),
    session_token_hash = VALUES(session_token_hash),
    device_label       = VALUES(device_label),
    last_activity      = VALUES(last_activity),
    expires_at         = VALUES(expires_at),
    revoked_at         = VALUES(revoked_at);

-- ============================================================================
-- 8. PAYMENT REQUESTS (Rahul requests INR 350 from Alex)
-- ============================================================================
INSERT INTO payment_requests
    (request_id, requester_account_id, payer_account_id, amount, status,
     expires_at, settled_transaction_id, created_at)
VALUES
    (1, 3, 1, 350.00, 'PENDING',
     DATE_ADD(NOW(), INTERVAL 7 DAY), NULL,
     DATE_SUB(NOW(), INTERVAL 1 HOUR))
ON DUPLICATE KEY UPDATE
    requester_account_id   = VALUES(requester_account_id),
    payer_account_id       = VALUES(payer_account_id),
    amount                 = VALUES(amount),
    status                 = VALUES(status),
    expires_at             = VALUES(expires_at),
    settled_transaction_id = VALUES(settled_transaction_id);

-- ============================================================================
-- 9. SECURITY EVENTS (audit trail)
-- ============================================================================
INSERT INTO security_events
    (event_id, user_id, session_id, transaction_id, action_type,
     verification_status, reason_code, event_details, event_time)
VALUES
    (1, 1, 1, NULL, 'USER_LOGIN', 'SUCCESS', 'CREDENTIALS_VALIDATED',
     '{"client":"FinTrack Swing UI 2.0","ip":"127.0.0.1"}',
     DATE_SUB(NOW(), INTERVAL 2 HOUR))
ON DUPLICATE KEY UPDATE
    user_id             = VALUES(user_id),
    session_id          = VALUES(session_id),
    transaction_id      = VALUES(transaction_id),
    action_type         = VALUES(action_type),
    verification_status = VALUES(verification_status),
    reason_code         = VALUES(reason_code),
    event_details       = VALUES(event_details),
    event_time          = VALUES(event_time);

-- ============================================================================
-- 10. CHAT MESSAGES (peer chat with an in-chat payment request)
-- ============================================================================
INSERT INTO chat_messages
    (message_id, sender_user_id, receiver_user_id, message_text,
     is_payment_request, request_amount, request_status, reference_number, created_at)
VALUES
    (1, 2, 1,
     'Hey Alex! Can you please send ₹500 for last night''s dinner?',
     TRUE, 500.00, 'PAID', 'FTX98106', DATE_SUB(NOW(), INTERVAL 25 HOUR)),

    (2, 1, 2,
     'Done! Paid via FinTrack.',
     FALSE, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 24 HOUR)),

    (3, 3, 1,
     'Hi Alex, please settle ₹350 for the shared cab booking.',
     TRUE, 350.00, 'PENDING', NULL, DATE_SUB(NOW(), INTERVAL 1 HOUR))
ON DUPLICATE KEY UPDATE
    message_text       = VALUES(message_text),
    is_payment_request = VALUES(is_payment_request),
    request_amount     = VALUES(request_amount),
    request_status     = VALUES(request_status),
    reference_number   = VALUES(reference_number);

-- ============================================================================
-- 11. SPENDING ALERTS
--     Intentionally empty: alerts are generated at runtime by
--     SpendingAlertService. The table is provisioned for P2/P3 persistence.
-- ============================================================================

-- ============================================================================
-- 12. SECURITY STATE / VERIFICATION GRANTS
--     Intentionally empty: rows are created on demand by the security flow.
-- ============================================================================

-- ============================================================================
-- VERIFICATION (read-only; run manually after seeding)
-- ============================================================================
-- SELECT 'users'            AS table_name, COUNT(*) AS rows FROM users
-- UNION ALL SELECT 'accounts',          COUNT(*) FROM accounts
-- UNION ALL SELECT 'transactions',      COUNT(*) FROM transactions
-- UNION ALL SELECT 'auth_sessions',     COUNT(*) FROM auth_sessions
-- UNION ALL SELECT 'security_events',   COUNT(*) FROM security_events
-- UNION ALL SELECT 'payment_requests',  COUNT(*) FROM payment_requests
-- UNION ALL SELECT 'spending_limits',   COUNT(*) FROM spending_limits
-- UNION ALL SELECT 'contacts',          COUNT(*) FROM contacts
-- UNION ALL SELECT 'chat_messages',     COUNT(*) FROM chat_messages
-- UNION ALL SELECT 'budgets',           COUNT(*) FROM budgets;
