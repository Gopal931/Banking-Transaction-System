# Database Documentation — Banking Transaction Processing System

**Related Documentation:**
- [Entity Relationship (ER) Diagram](../er-diagram.md)
- [System Architecture](../architecture.md)
- [Technical Design Document](../design/design-document.md)
- [Database Analysis & EXPLAIN ANALYZE Evidence](../../evidence/full-stack-development-plan/database-analysis.md)

---

## 1. Database Overview

### Why PostgreSQL Is Used
PostgreSQL (`14+`) provides strict ACID transactions, row-level pessimistic locking (`SELECT ... FOR UPDATE`), rich `CHECK` and `UNIQUE` constraints, `NUMERIC(19, 2)` exact decimal arithmetic for currency, and `TIMESTAMPTZ` timezone-aware timestamps.

### Role in the Banking System
PostgreSQL (`banking_db`) is the single source of truth for:
- Customer profiles and bank account balances.
- Completed and reversed money movements (`bank_transaction`).
- Immutable before/after balance audit trails (`transaction_audit`).
- Rejected/failed transaction records (`failed_transaction`).
- Authentication credentials, one-time activation tokens, and revoked JWTs (`app_user`, `customer_activation_token`, `revoked_jwt`).

### How Spring Boot Connects to PostgreSQL
From [application.properties](../../backend/src/main/resources/application.properties):
- **JDBC URL:** `${DB_URL:jdbc:postgresql://localhost:5432/banking_db}` (`org.postgresql.Driver`).
- **Connection Pool:** HikariCP (`BankingHikariPool`, `maximum-pool-size=10`, `minimum-idle=2`, `connection-timeout=30000`, `initialization-fail-timeout=0`).
- **Schema Validation:** `spring.jpa.hibernate.ddl-auto=validate` ensures Hibernate validates all entity mappings against the PostgreSQL schema on startup without auto-modifying tables. Flyway is disabled (`spring.flyway.enabled=false`).
- **Data Access:** Core banking CRUD and pessimistic locking use Spring Data JPA; dashboard analytics and SQL reports use `NamedParameterJdbcTemplate` and `JdbcTemplate`.

---

## 2. Database Schema

### Core Banking Tables ([database/schema.sql](../../database/schema.sql))

#### 1. `customer`
Stores retail and corporate banking customer profiles.
- **Columns:** `id` (`BIGINT` identity PK), `first_name` (`VARCHAR(50)`), `last_name` (`VARCHAR(50)`), `email` (`VARCHAR(100)`), `phone` (`VARCHAR(20)`), `status` (`VARCHAR(20)`, default `'ACTIVE'`), `created_at`, `updated_at` (`TIMESTAMPTZ`).
- **Constraints:** `uq_customer_email UNIQUE (email)`, `chk_customer_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED', 'CLOSED'))`.

#### 2. `account`
Stores customer bank accounts and balances.
- **Columns:** `id` (`BIGINT` identity PK), `customer_id` (`BIGINT` FK), `account_number` (`VARCHAR(20)`), `account_type` (`VARCHAR(20)`), `balance` (`NUMERIC(19, 2)`, default `0.00`), `currency` (`VARCHAR(3)`, default `'USD'`), `status` (`VARCHAR(20)`, default `'ACTIVE'`), `version` (`BIGINT`, default `0`, optimistic locking), `created_at`, `updated_at` (`TIMESTAMPTZ`).
- **Keys & Constraints:**
  - `fk_account_customer FOREIGN KEY (customer_id) REFERENCES customer(id) ON DELETE RESTRICT`
  - `uq_account_number UNIQUE (account_number)`
  - `chk_account_type CHECK (account_type IN ('CHECKING', 'SAVINGS', 'MONEY_MARKET', 'CERTIFICATE_OF_DEPOSIT'))`
  - `chk_account_balance CHECK (balance >= 0.00)`
  - `chk_account_status CHECK (status IN ('ACTIVE', 'DORMANT', 'FROZEN', 'CLOSED'))`
- **Indexes:** `idx_account_customer_id (customer_id)`, `idx_account_status (status)`.

#### 3. `bank_transaction`
Records deposits, withdrawals, and transfers.
- **Columns:** `id` (`BIGINT` identity PK), `transaction_reference` (`VARCHAR(64)`), `idempotency_key` (`VARCHAR(128)`, nullable), `source_account_id` (`BIGINT` FK, nullable), `target_account_id` (`BIGINT` FK, nullable), `transaction_type` (`VARCHAR(20)`), `amount` (`NUMERIC(19, 2)`), `currency` (`VARCHAR(3)`, default `'USD'`), `status` (`VARCHAR(20)`, default `'PENDING'`), `description` (`VARCHAR(255)`), `created_at`, `completed_at`, `updated_at` (`TIMESTAMPTZ`).
- **Keys & Constraints:**
  - `uq_transaction_reference UNIQUE (transaction_reference)`
  - `uq_transaction_idempotency_key UNIQUE (idempotency_key)`
  - `fk_transaction_source_account` & `fk_transaction_target_account` (`REFERENCES account(id) ON DELETE RESTRICT`)
  - `chk_transaction_type CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER'))`
  - `chk_transaction_amount CHECK (amount > 0.00)`
  - `chk_transaction_status CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'REVERSED'))`
  - `chk_transaction_party_rules` (enforces `DEPOSIT` has target only, `WITHDRAWAL` has source only, `TRANSFER` has both and `source_account_id <> target_account_id`).
- **Indexes:** `idx_bank_tx_source`, `idx_bank_tx_target`, `idx_bank_tx_created_at`, `idx_bank_tx_status`, `idx_bank_tx_daily_reconciliation (created_at DESC, transaction_type, status)`.

#### 4. `transaction_audit`
Immutable ledger recording account balance before and after each movement.
- **Columns:** `id` (`BIGINT` identity PK), `transaction_id` (`BIGINT` FK), `account_id` (`BIGINT` FK), `action_type` (`VARCHAR(20)`), `amount` (`NUMERIC(19, 2)`), `balance_before` (`NUMERIC(19, 2)`), `balance_after` (`NUMERIC(19, 2)`), `created_at` (`TIMESTAMPTZ`).
- **Keys & Constraints:**
  - `fk_audit_transaction REFERENCES bank_transaction(id) ON DELETE CASCADE`
  - `fk_audit_account REFERENCES account(id) ON DELETE RESTRICT`
  - `chk_audit_action_type CHECK (action_type IN ('CREDIT', 'DEBIT'))`
  - `chk_audit_amount CHECK (amount > 0.00)`, `chk_audit_balance_before >= 0.00`, `chk_audit_balance_after >= 0.00`
  - `chk_audit_math_consistency` (enforces `balance_after = balance_before + amount` for `CREDIT` and `balance_before - amount` for `DEBIT`).
- **Indexes:** `idx_audit_transaction_id`, `idx_audit_account_id`, `idx_audit_statement_lookup (account_id, created_at DESC)`.

#### 5. `failed_transaction`
Dead-letter table persisting rejected transaction attempts independently of primary rollbacks.
- **Columns:** `id` (`BIGINT` identity PK), `transaction_reference` (`VARCHAR(64)`), `transaction_id` (`BIGINT` FK, nullable in SQL; not mapped in `FailedTransaction.java`), `source_account_id` (`BIGINT` FK, nullable), `target_account_id` (`BIGINT` FK, nullable), `transaction_type` (`VARCHAR(20)`), `amount` (`NUMERIC(19, 2)`), `error_code` (`VARCHAR(50)`), `error_message` (`TEXT`), `failed_at` (`TIMESTAMPTZ`).
- **Keys & Constraints:** `ON DELETE SET NULL` FKs to `bank_transaction(id)` and `account(id)`, `chk_failed_tx_type`, `chk_failed_tx_amount (amount > 0.00)`.
- **Indexes:** `idx_failed_tx_source`, `idx_failed_tx_failed_at`, `idx_failed_tx_error_code`, `idx_failed_tx_error_analysis (failed_at DESC, error_code)`.

### Authentication Tables ([database/phase-8-auth-schema.sql](../../database/phase-8-auth-schema.sql))

#### 6. `app_user`
Stores Admin and Customer login credentials, roles, and lockout state.
- **Columns:** `id` (`BIGINT` identity PK), `email` (`VARCHAR(100)`), `password_hash` (`VARCHAR(255)`, nullable until activation), `role` (`VARCHAR(20)`), `customer_id` (`BIGINT` FK, nullable for `ADMIN`), `status` (`VARCHAR(30)`, default `'PENDING_ACTIVATION'`), `failed_login_attempts` (`INTEGER`), `locked_until` (`TIMESTAMPTZ`), `token_version` (`BIGINT`), `last_login_at`, `created_at`, `updated_at`.
- **Constraints:** `uq_app_user_email`, `uq_app_user_customer`, `fk_app_user_customer REFERENCES customer(id) ON DELETE RESTRICT`, `chk_app_user_role ('ADMIN', 'CUSTOMER')`, `chk_app_user_status ('PENDING_ACTIVATION', 'ACTIVE', 'LOCKED', 'DISABLED')`, `chk_app_user_role_customer`, `chk_app_user_email_normalized`, `chk_app_user_active_password`, `chk_app_user_failed_attempts >= 0`, `chk_app_user_token_version >= 0`.

#### 7. `customer_activation_token`
Stores SHA-256 hashes of one-time, 24-hour customer activation tokens.
- **Columns:** `id` (`BIGINT` identity PK), `user_id` (`BIGINT` FK), `token_hash` (`VARCHAR(64)`), `expires_at`, `used_at`, `revoked_at`, `created_at`.
- **Constraints & Indexes:** `uq_activation_token_hash`, `fk_activation_token_user REFERENCES app_user(id) ON DELETE CASCADE`, `idx_activation_token_user`, `idx_activation_token_expires`.

#### 8. `revoked_jwt`
Stores revoked JWT IDs (`jti`) until their natural expiration time.
- **Columns:** `jti` (`VARCHAR(64)` PK), `expires_at` (`TIMESTAMPTZ`), `revoked_at` (`TIMESTAMPTZ`).
- **Index:** `idx_revoked_jwt_expires (expires_at)`.

---

## 3. Database Relationships

- **`customer` to `account` (One-to-Many):** One customer can own multiple bank accounts (`account.customer_id -> customer.id`, `ON DELETE RESTRICT`).
- **`customer` to `app_user` (Optional One-to-One):** Each `CUSTOMER` login row links uniquely to one `customer` (`app_user.customer_id -> customer.id`), while `ADMIN` rows have `customer_id IS NULL`.
- **`app_user` to `customer_activation_token` (One-to-Many):** One user can have multiple activation tokens over time (e.g., resends), deleted automatically via `ON DELETE CASCADE`.
- **`account` to `bank_transaction` (One-to-Many via source/target):** An account can be the `source_account_id` (withdrawals/transfers) or `target_account_id` (deposits/transfers) of many transactions.
- **`bank_transaction` & `account` to `transaction_audit` (One-to-Many):** A deposit or withdrawal generates 1 audit row; a transfer generates 2 audit rows (`DEBIT` and `CREDIT`).
- **`account` to `failed_transaction` (One-to-Many, nullable):** Failed attempts reference `source_account_id` and/or `target_account_id` (`ON DELETE SET NULL`).

See the visual diagram in [docs/er-diagram.md](../er-diagram.md).

---

## 4. Schema Creation

Execute the schema scripts against `banking_db` in this exact order:

1. **[database/schema.sql](../../database/schema.sql) (Run First):**
   - **Destructive Warning:** Begins with `DROP TABLE IF EXISTS failed_transaction, transaction_audit, bank_transaction, account, customer CASCADE;`. Only run on initial setup or when intentionally resetting core banking tables.
   - Creates the 5 core banking tables, constraints, and 14 indexes.
2. **[database/phase-8-auth-schema.sql](../../database/phase-8-auth-schema.sql) (Run Second):**
   - Uses `CREATE TABLE IF NOT EXISTS` and `CREATE INDEX IF NOT EXISTS` (non-destructive).
   - Must run **after** `schema.sql` because `app_user.customer_id` references `customer(id)`.

---

## 5. Seed Data

- **File:** [database/seed-data.sql](../../database/seed-data.sql)
- **Destructive Warning:** Runs `DELETE FROM` on `failed_transaction`, `transaction_audit`, `bank_transaction`, `account`, and `customer` before inserting sample data.
- **Records Inserted:**
  - `3` sample customers (`Alex Morgan`, `Sarah Connor`, `Wayne Enterprises`).
  - `4` sample accounts (`ACCT-CHK-8921`, `ACCT-SAV-3410`, `ACCT-CHK-9811`, `ACCT-CORP-5520`).
  - `4` successful `bank_transaction` rows (`1` `DEPOSIT`, `1` `WITHDRAWAL`, `2` `TRANSFER`s).
  - `4` `transaction_audit` rows.
  - `1` `failed_transaction` row (`INSUFFICIENT_FUNDS`).
  - Synchronizes PostgreSQL identity sequences via `setval(pg_get_serial_sequence(...))`.
- **Login Credentials:** `seed-data.sql` does **not** insert any `app_user` login credentials or passwords. Admin login credentials are provisioned on startup via `AdminBootstrapRunner` when `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD` are configured.

---

## 6. SQL Reports

All five mandatory reporting queries are defined in [database/reports.sql](../../database/reports.sql) and exposed to `ADMIN` users by [AdminReportsRepository.java](../../backend/src/main/java/com/newgen/banking/repository/AdminReportsRepository.java) and [AdminReportsController.java](../../backend/src/main/java/com/newgen/banking/controller/AdminReportsController.java):

| # | Report | SQL Logic & Backend Endpoint |
|---|---|---|
| 1 | **Top 10 Accounts by Transaction Volume** | `UNION` of `source_account_id` and `target_account_id` on `SUCCESS` rows in `bank_transaction` (counting volume as transaction count without double-counting transfers within one account), joined to `account` and `customer`, `ORDER BY transaction_volume_count DESC LIMIT 10` (`GET /api/admin/reports/top-accounts`). |
| 2 | **Failed Transactions Grouped by Reason** | Aggregates `failed_transaction` by `error_code` and `UNION ALL`s any unlinked `bank_transaction` rows (`status = 'FAILED'`) deduplicated via `NOT EXISTS (... ft.transaction_reference = bt.transaction_reference)` (`GET /api/admin/reports/failed-by-reason`). |
| 3 | **Daily Transaction Amount by Type** | Groups `SUCCESS` `bank_transaction` rows by UTC day (`CAST(created_at AT TIME ZONE 'UTC' AS date)`) and `transaction_type` with optional `startDate`/`endDate` bounds (`GET /api/admin/reports/daily-by-type`). |
| 4 | **Accounts with More Than N Transactions** | Joins `account`, `customer`, and the deduplicated `SUCCESS` participation CTE with `HAVING COUNT(p.transaction_id) > :minTransactions` (`GET /api/admin/reports/high-activity-accounts`). |
| 5 | **Complete Transaction History for a Customer** | Selects `DISTINCT bt.id` where `source_account_id` or `target_account_id` belongs to `:customerId` (with optional UTC date bounds), joined to source/target `account_number`, ordered newest first (`GET /api/admin/reports/customer-history/{customerId}`). |

---

## 7. Performance and Query Optimization

PostgreSQL `EXPLAIN (ANALYZE, BUFFERS)` was executed via pgAdmin Query Tool against `banking_db` on the seed dataset ([database-analysis.md](../../evidence/full-stack-development-plan/database-analysis.md)):

| Query | Planning Time | Execution Time | Rows Returned | Buffer Hits | Plan Observations |
|---|---:|---:|---:|---:|---|
| **Report 1: Top 10 Accounts** | `43.100 ms` | `0.364 ms` | `10` | `10` | Sequential scans on `bank_transaction`, Hash Joins (`account`, `customer`), `HashAggregate`, `Quicksort` (`26 KB`). |
| **Report 3: Daily Amount by Type** (`2026-01-01`–`2026-12-31`) | `22.848 ms` | `0.288 ms` | `11` (`20` scanned) | `4` | Sequential scan on `bank_transaction`, `GroupAggregate`, `Quicksort` (`25 KB`). |
| **Report 5: Customer History** (`customer_id = 1`) | `0.873 ms` | `0.391 ms` | `11` | `5` | Sequential scan + Nested Loop ownership check, `HashAggregate` deduplication, Hash Joins, `Quicksort`. |

### Index Usage & Justification
- Existing indexes (`idx_account_customer_id`, `idx_bank_tx_source`, `idx_bank_tx_target`, `idx_bank_tx_daily_reconciliation`, `idx_audit_statement_lookup`, `idx_failed_tx_error_analysis`, etc.) support foreign-key joins, date-range reconciliation, and error reporting at scale.
- On the small seed dataset, PostgreSQL chose sequential scans because the tables fit in a few buffer pages (`< 0.4 ms` execution). No speculative indexes were added; index tuning should be revisited only after `EXPLAIN (ANALYZE, BUFFERS)` testing on a larger dataset.

---

## 8. Database Safety

- **Transaction Consistency:** `TransactionService` wraps deposits, withdrawals, and transfers in `@Transactional`, ensuring `account`, `bank_transaction`, and `transaction_audit` commit or roll back together.
- **Foreign Key Protection:** `ON DELETE RESTRICT` prevents deleting customers with accounts, accounts with transactions/audits, or customers with `app_user` records. `failed_transaction` uses `ON DELETE SET NULL` so failure logs do not block cleanup.
- **Duplicate Prevention:** `uq_transaction_reference` and `uq_transaction_idempotency_key` enforce uniqueness at the PostgreSQL level, stopping concurrent duplicate retries even under race conditions.
- **Balance & Ledger Constraints:** `chk_account_balance (balance >= 0.00)` and `chk_audit_math_consistency` enforce non-negative balances and exact ledger arithmetic at the database layer.
- **Rollback & Independent Failure Logging:** Failed banking operations roll back completely inside `TransactionService`, while `FailedTransactionService` (`Propagation.REQUIRES_NEW`) commits sanitized failure details independently.
