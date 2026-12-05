-- ============================================================================
-- FINTRACK - CANONICAL MYSQL 8.0+ SCHEMA (DATABASE: fintrack_new)
-- Tagline: Pay Smart. Spend Wise. Stay Secure.
-- ----------------------------------------------------------------------------
-- P0 DATABASE FOUNDATION
--
-- Source of truth:
--   * src/fintrack/dao/jdbc/*.java  (JDBC DAO column usage)
--   * src/fintrack/model/*.java     (domain types, nullability, enum values)
--   * src/fintrack/util/PasswordSecurityUtil.java (PBKDF2 metadata)
--
-- IMPORTANT:
--   * This script is non-destructive. It uses CREATE ... IF NOT EXISTS and
--     contains NO DROP, TRUNCATE, or DELETE statements.
--   * It does NOT alter pre-existing tables. If a legacy fintrack_db schema is
--     present, migrate it deliberately; this file will only create missing
--     tables in fintrack_new.
--   * MySQL 8.0.16+ is recommended so CHECK constraints are enforced.
--   * All primary/foreign keys are signed BIGINT to match IdConverter and
--     the Java String <-> long boundary.
--   * Password hashes are PBKDF2-HMAC-SHA256 (Base64) with a 32-byte
--     VARBINARY salt. Demo hashes are in database/seed.sql.
--   * transactions.transaction_type accepts the full domain enum
--     (EXPENSE, TRANSFER, RECEIVED, DEPOSIT, WITHDRAWAL, PAYMENT_REQUEST).
--     JdbcTransactionDao currently writes a narrower subset and collapses
--     EXPENSE/RECEIVED to TRANSFER; the wider DB enum prevents semantic data
--     loss when P1 maps the domain faithfully.
-- ============================================================================

SET NAMES utf8mb4;
SET time_zone = '+00:00';

CREATE DATABASE IF NOT EXISTS fintrack_new
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE fintrack_new;

-- ============================================================================
-- 1. USERS
--    Required by JdbcUserDao.
--    user_id BIGINT AUTO_INCREMENT; email is the unique login handle.
--    password_salt is VARBINARY(32) (PasswordSecurityUtil.SALT_LENGTH_BYTES).
-- ============================================================================
CREATE TABLE IF NOT EXISTS users (
    user_id             BIGINT          NOT NULL AUTO_INCREMENT,
    full_name           VARCHAR(100)    NOT NULL,
    email               VARCHAR(150)    NOT NULL,
    phone               VARCHAR(15)     NULL,
    password_hash       VARCHAR(255)    NOT NULL,
    password_salt       VARBINARY(32)   NOT NULL,
    password_algorithm  VARCHAR(50)     NOT NULL,
    password_iterations INT             NOT NULL,
    account_status      ENUM('ACTIVE','BLOCKED','INACTIVE') NOT NULL DEFAULT 'ACTIVE',
    password_changed_at DATETIME        NULL DEFAULT NULL,
    created_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id),
    UNIQUE KEY uq_users_email (email),
    UNIQUE KEY uq_users_phone (phone),
    KEY idx_users_account_status (account_status),
    CONSTRAINT chk_users_email_nonblank CHECK (CHAR_LENGTH(TRIM(email)) > 0),
    CONSTRAINT chk_users_iterations_positive CHECK (password_iterations > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='User credentials, PBKDF2 metadata, and account status';

-- ============================================================================
-- 2. ACCOUNTS
--    Required by JdbcAccountDao. One account per user (user_id UNIQUE).
-- ============================================================================
CREATE TABLE IF NOT EXISTS accounts (
    account_id      BIGINT          NOT NULL AUTO_INCREMENT,
    user_id         BIGINT          NOT NULL,
    account_number  VARCHAR(32)     NOT NULL,
    balance         DECIMAL(15,2)   NOT NULL DEFAULT 0.00,
    currency        VARCHAR(8)      NOT NULL DEFAULT 'INR',
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (account_id),
    UNIQUE KEY uq_accounts_user_id (user_id),
    UNIQUE KEY uq_accounts_account_number (account_number),
    CONSTRAINT fk_accounts_user FOREIGN KEY (user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT chk_accounts_balance_nonnegative CHECK (balance >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Wallet balances; one account per user';

-- ============================================================================
-- 3. TRANSACTIONS
--    Required by JdbcTransactionDao.
--    sender_account_id / receiver_account_id are nullable:
--      * DEPOSIT    -> sender_account_id IS NULL
--      * WITHDRAWAL -> receiver_account_id IS NULL
--    description maps to Transaction.note.
--    Reference numbers are synthesized from transaction_id as FTX-%08d.
-- ============================================================================
CREATE TABLE IF NOT EXISTS transactions (
    transaction_id      BIGINT          NOT NULL AUTO_INCREMENT,
    sender_account_id   BIGINT          NULL,
    receiver_account_id BIGINT          NULL,
    transaction_type    ENUM('EXPENSE','TRANSFER','RECEIVED','DEPOSIT','WITHDRAWAL','PAYMENT_REQUEST') NOT NULL,
    amount              DECIMAL(15,2)   NOT NULL,
    status              ENUM('SUCCESS','PENDING','FAILED','CANCELLED') NOT NULL DEFAULT 'SUCCESS',
    idempotency_key     VARCHAR(100)    NOT NULL,
    description         TEXT            NULL,
    created_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at        TIMESTAMP       NULL DEFAULT NULL,
    PRIMARY KEY (transaction_id),
    UNIQUE KEY uq_transactions_idempotency_key (idempotency_key),
    KEY idx_transactions_sender_account (sender_account_id),
    KEY idx_transactions_receiver_account (receiver_account_id),
    KEY idx_transactions_created_at (created_at),
    KEY idx_transactions_type (transaction_type),
    KEY idx_transactions_status (status),
    CONSTRAINT fk_transactions_sender_account FOREIGN KEY (sender_account_id)
        REFERENCES accounts (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_transactions_receiver_account FOREIGN KEY (receiver_account_id)
        REFERENCES accounts (account_id) ON DELETE RESTRICT,
    CONSTRAINT chk_transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_transactions_idempotency_nonblank CHECK (CHAR_LENGTH(TRIM(idempotency_key)) > 0),
    CONSTRAINT chk_transactions_at_least_one_account CHECK (
        sender_account_id IS NOT NULL OR receiver_account_id IS NOT NULL
    ),
    CONSTRAINT chk_transactions_distinct_accounts CHECK (
        sender_account_id IS NULL
        OR receiver_account_id IS NULL
        OR sender_account_id <> receiver_account_id
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Financial ledger with idempotency and nullable deposit/withdrawal sides';

-- ============================================================================
-- 4. AUTH SESSIONS
--    Required by JdbcSessionDao. session_token_hash is a 64-char SHA-256 hex.
-- ============================================================================
CREATE TABLE IF NOT EXISTS auth_sessions (
    session_id          BIGINT          NOT NULL AUTO_INCREMENT,
    user_id             BIGINT          NOT NULL,
    session_token_hash  CHAR(64)        NOT NULL,
    device_label        VARCHAR(100)    NULL,
    created_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_activity       TIMESTAMP       NULL DEFAULT NULL,
    expires_at          TIMESTAMP       NOT NULL,
    revoked_at          TIMESTAMP       NULL DEFAULT NULL,
    PRIMARY KEY (session_id),
    UNIQUE KEY uq_auth_sessions_token_hash (session_token_hash),
    KEY idx_auth_sessions_user_id (user_id),
    KEY idx_auth_sessions_expires_at (expires_at),
    CONSTRAINT fk_auth_sessions_user FOREIGN KEY (user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    -- Hex format is additionally enforced in JdbcSessionDao.
    CONSTRAINT chk_auth_sessions_token_hash_length CHECK (CHAR_LENGTH(session_token_hash) = 64)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Authenticated sessions with single-use revocation support';

-- ============================================================================
-- 5. SECURITY STATE
--    Required by JdbcSecurityStateDao.
--    user_id is the natural PK (one lockout row per user).
-- ============================================================================
CREATE TABLE IF NOT EXISTS security_state (
    user_id             BIGINT          NOT NULL,
    failed_attempts     INT             NOT NULL DEFAULT 0,
    locked_until        DATETIME        NULL DEFAULT NULL,
    last_failed_attempt TIMESTAMP       NULL DEFAULT NULL,
    last_successful_auth TIMESTAMP      NULL DEFAULT NULL,
    updated_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_security_state_user FOREIGN KEY (user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT chk_security_state_failed_attempts_nonnegative CHECK (failed_attempts >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Per-user failed-attempt and lockout state';

-- ============================================================================
-- 6. PAYMENT REQUESTS
--    Required by JdbcPaymentRequestDao.
--    Created before verification_grants because grants reference requests.
-- ============================================================================
CREATE TABLE IF NOT EXISTS payment_requests (
    request_id              BIGINT          NOT NULL AUTO_INCREMENT,
    requester_account_id    BIGINT          NOT NULL,
    payer_account_id        BIGINT          NOT NULL,
    amount                  DECIMAL(15,2)   NOT NULL,
    status                  ENUM('PENDING','PAID','REJECTED','EXPIRED') NOT NULL DEFAULT 'PENDING',
    expires_at              TIMESTAMP       NOT NULL,
    settled_transaction_id  BIGINT          NULL DEFAULT NULL,
    created_at              TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (request_id),
    KEY idx_payment_requests_requester (requester_account_id),
    KEY idx_payment_requests_payer (payer_account_id),
    KEY idx_payment_requests_status (status),
    KEY idx_payment_requests_created_at (created_at),
    CONSTRAINT fk_payment_requests_requester FOREIGN KEY (requester_account_id)
        REFERENCES accounts (account_id) ON DELETE CASCADE,
    CONSTRAINT fk_payment_requests_payer FOREIGN KEY (payer_account_id)
        REFERENCES accounts (account_id) ON DELETE CASCADE,
    CONSTRAINT fk_payment_requests_settled_tx FOREIGN KEY (settled_transaction_id)
        REFERENCES transactions (transaction_id) ON DELETE SET NULL,
    CONSTRAINT chk_payment_requests_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_payment_requests_distinct_accounts CHECK (requester_account_id <> payer_account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Peer/merchant payment requests and settlement links';

-- ============================================================================
-- 7. VERIFICATION GRANTS
--    Required by JdbcVerificationGrantDao.
--    grant_token_hash is a 64-char SHA-256 hex.
--    amount, recipient_account_id, payment_request_id and resource_reference
--    are nullable because the DAO uses MySQL null-safe equality (<=>).
-- ============================================================================
CREATE TABLE IF NOT EXISTS verification_grants (
    grant_id            BIGINT          NOT NULL AUTO_INCREMENT,
    session_id          BIGINT          NOT NULL,
    user_id             BIGINT          NOT NULL,
    grant_token_hash    CHAR(64)        NOT NULL,
    action_type         VARCHAR(60)     NOT NULL,
    recipient_account_id BIGINT         NULL DEFAULT NULL,
    payment_request_id  BIGINT          NULL DEFAULT NULL,
    amount              DECIMAL(15,2)   NULL DEFAULT NULL,
    resource_reference  VARCHAR(100)    NULL DEFAULT NULL,
    issued_at           TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at          TIMESTAMP       NOT NULL,
    consumed_at         TIMESTAMP       NULL DEFAULT NULL,
    PRIMARY KEY (grant_id),
    UNIQUE KEY uq_verification_grants_token_hash (grant_token_hash),
    KEY idx_verification_grants_user_id (user_id),
    KEY idx_verification_grants_session_id (session_id),
    KEY idx_verification_grants_payment_request_id (payment_request_id),
    KEY idx_verification_grants_recipient_account_id (recipient_account_id),
    KEY idx_verification_grants_consumption (
        user_id, session_id, action_type, consumed_at, expires_at
    ),
    CONSTRAINT fk_verification_grants_session FOREIGN KEY (session_id)
        REFERENCES auth_sessions (session_id) ON DELETE CASCADE,
    CONSTRAINT fk_verification_grants_user FOREIGN KEY (user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_verification_grants_recipient FOREIGN KEY (recipient_account_id)
        REFERENCES accounts (account_id) ON DELETE SET NULL,
    CONSTRAINT fk_verification_grants_payment_request FOREIGN KEY (payment_request_id)
        REFERENCES payment_requests (request_id) ON DELETE SET NULL,
    CONSTRAINT chk_verification_grants_token_hash_length CHECK (CHAR_LENGTH(grant_token_hash) = 64),
    CONSTRAINT chk_verification_grants_action_nonblank CHECK (CHAR_LENGTH(TRIM(action_type)) > 0),
    CONSTRAINT chk_verification_grants_amount_positive CHECK (amount IS NULL OR amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Scoped, single-use authorization grants for sensitive operations';

-- ============================================================================
-- 8. SECURITY EVENTS
--    Required by JdbcSecurityEventDao.
--    event_details is MySQL JSON (DAO validates with JsonValidator first).
--    session_id / transaction_id are nullable and use ON DELETE SET NULL.
-- ============================================================================
CREATE TABLE IF NOT EXISTS security_events (
    event_id            BIGINT          NOT NULL AUTO_INCREMENT,
    user_id             BIGINT          NOT NULL,
    session_id          BIGINT          NULL DEFAULT NULL,
    transaction_id      BIGINT          NULL DEFAULT NULL,
    action_type         VARCHAR(100)    NOT NULL,
    verification_status ENUM('SUCCESS','FAILED','CANCELLED','LOCKED') NOT NULL,
    reason_code         VARCHAR(100)    NULL DEFAULT NULL,
    event_details       JSON            NULL DEFAULT NULL,
    event_time          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (event_id),
    KEY idx_security_events_user_id (user_id),
    KEY idx_security_events_event_time (event_time),
    KEY idx_security_events_session_id (session_id),
    KEY idx_security_events_transaction_id (transaction_id),
    CONSTRAINT fk_security_events_user FOREIGN KEY (user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_security_events_session FOREIGN KEY (session_id)
        REFERENCES auth_sessions (session_id) ON DELETE SET NULL,
    CONSTRAINT fk_security_events_transaction FOREIGN KEY (transaction_id)
        REFERENCES transactions (transaction_id) ON DELETE SET NULL,
    CONSTRAINT chk_security_events_action_nonblank CHECK (CHAR_LENGTH(TRIM(action_type)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Immutable security audit trail';

-- ============================================================================
-- 9. SPENDING LIMITS
--    Required by JdbcSpendingLimitDao.
--    One row per (account, period_type).
-- ============================================================================
CREATE TABLE IF NOT EXISTS spending_limits (
    limit_id        BIGINT          NOT NULL AUTO_INCREMENT,
    account_id      BIGINT          NOT NULL,
    period_type     ENUM('DAILY','WEEKLY','MONTHLY') NOT NULL,
    limit_amount    DECIMAL(15,2)   NOT NULL,
    updated_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (limit_id),
    UNIQUE KEY uq_spending_limits_account_period (account_id, period_type),
    KEY idx_spending_limits_account_id (account_id),
    CONSTRAINT fk_spending_limits_account FOREIGN KEY (account_id)
        REFERENCES accounts (account_id) ON DELETE CASCADE,
    CONSTRAINT chk_spending_limits_amount_positive CHECK (limit_amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Daily/weekly/monthly consumption limits per account';

-- ============================================================================
-- 10. CONTACTS
--     Provisioned for the future JdbcContactDao (P2). Matches Contact model.
--     contact_user_id refers to the referenced FinTrack user.
-- ============================================================================
CREATE TABLE IF NOT EXISTS contacts (
    contact_id      BIGINT          NOT NULL AUTO_INCREMENT,
    owner_user_id   BIGINT          NOT NULL,
    contact_user_id BIGINT          NOT NULL,
    name            VARCHAR(120)    NOT NULL,
    mobile_number   VARCHAR(15)     NOT NULL,
    payment_id      VARCHAR(64)     NOT NULL,
    avatar_color    VARCHAR(16)     NOT NULL DEFAULT '#6C5CE7',
    PRIMARY KEY (contact_id),
    UNIQUE KEY uq_contacts_owner_contact (owner_user_id, contact_user_id),
    KEY idx_contacts_owner_user_id (owner_user_id),
    KEY idx_contacts_contact_user_id (contact_user_id),
    CONSTRAINT fk_contacts_owner FOREIGN KEY (owner_user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_contacts_contact_user FOREIGN KEY (contact_user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT chk_contacts_distinct_users CHECK (owner_user_id <> contact_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Saved contacts/address book (JDBC DAO planned in P2)';

-- ============================================================================
-- 11. CHAT MESSAGES
--     Provisioned for the future JdbcChatDao (P2). Matches ChatMessage model.
--     request_status uses the model's PENDING/PAID/CANCELLED vocabulary.
-- ============================================================================
CREATE TABLE IF NOT EXISTS chat_messages (
    message_id          BIGINT          NOT NULL AUTO_INCREMENT,
    sender_user_id      BIGINT          NOT NULL,
    receiver_user_id    BIGINT          NOT NULL,
    message_text        TEXT            NOT NULL,
    is_payment_request  BOOLEAN         NOT NULL DEFAULT FALSE,
    request_amount      DECIMAL(15,2)   NULL DEFAULT NULL,
    request_status      ENUM('PENDING','PAID','CANCELLED') NULL DEFAULT NULL,
    reference_number    VARCHAR(64)     NULL DEFAULT NULL,
    created_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (message_id),
    KEY idx_chat_messages_participants (sender_user_id, receiver_user_id),
    KEY idx_chat_messages_created_at (created_at),
    KEY idx_chat_messages_request_status (request_status),
    CONSTRAINT fk_chat_messages_sender FOREIGN KEY (sender_user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_chat_messages_receiver FOREIGN KEY (receiver_user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT chk_chat_messages_distinct_users CHECK (sender_user_id <> receiver_user_id),
    CONSTRAINT chk_chat_messages_request_amount_positive CHECK (
        request_amount IS NULL OR request_amount > 0
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Peer chat and in-chat payment requests (JDBC DAO planned in P2)';

-- ============================================================================
-- 12. BUDGETS
--     Provisioned for the future JdbcBudgetDao (P2). Matches Budget model.
--     period format is YYYY-MM (e.g. 2026-12); one row per user/category/period.
-- ============================================================================
CREATE TABLE IF NOT EXISTS budgets (
    budget_id       BIGINT          NOT NULL AUTO_INCREMENT,
    user_id         BIGINT          NOT NULL,
    category        ENUM('FOOD','TRANSPORT','SHOPPING','BILLS','EDUCATION','ENTERTAINMENT','PERSONAL','OTHER','TRANSFER','DEPOSIT','WITHDRAWAL') NOT NULL,
    allocated_amount DECIMAL(15,2)  NOT NULL,
    period          CHAR(7)         NOT NULL,
    PRIMARY KEY (budget_id),
    UNIQUE KEY uq_budgets_user_category_period (user_id, category, period),
    KEY idx_budgets_user_period (user_id, period),
    CONSTRAINT fk_budgets_user FOREIGN KEY (user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    -- Zero is allowed (BudgetService guards divide-by-zero); negative is not.
    CONSTRAINT chk_budgets_amount_nonnegative CHECK (allocated_amount >= 0),
    CONSTRAINT chk_budgets_period_format CHECK (
        CHAR_LENGTH(period) = 7 AND SUBSTRING(period, 5, 1) = '-'
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Monthly category budgets (JDBC DAO planned in P2)';

-- ============================================================================
-- 13. SPENDING ALERTS
--     Requested for the P0 foundation. The current JdbcSpendingLimitDao keeps
--     alerts in memory (see its class comment); this table is provisioned so
--     P2/P3 can persist them without another schema change.
--     threshold_percent values are 50, 80, 100, and 101 (exceeded).
-- ============================================================================
CREATE TABLE IF NOT EXISTS spending_alerts (
    alert_id            BIGINT          NOT NULL AUTO_INCREMENT,
    user_id             BIGINT          NOT NULL,
    limit_type          ENUM('DAILY','WEEKLY','MONTHLY') NOT NULL,
    threshold_percent   INT             NOT NULL,
    current_spent       DECIMAL(15,2)   NOT NULL,
    limit_amount        DECIMAL(15,2)   NOT NULL,
    alert_message       VARCHAR(255)    NOT NULL,
    period_identifier   VARCHAR(32)     NOT NULL,
    created_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (alert_id),
    KEY idx_spending_alerts_user_id (user_id),
    KEY idx_spending_alerts_lookup (user_id, limit_type, threshold_percent, period_identifier),
    CONSTRAINT fk_spending_alerts_user FOREIGN KEY (user_id)
        REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT chk_spending_alerts_threshold CHECK (threshold_percent IN (50, 80, 100, 101)),
    CONSTRAINT chk_spending_alerts_current_spent_nonnegative CHECK (current_spent >= 0),
    CONSTRAINT chk_spending_alerts_limit_positive CHECK (limit_amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Threshold alert history (persistence planned in P2/P3)';
