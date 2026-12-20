# 4. Database Analysis

## Core Banking Tables (`database/schema.sql`)
1. **`customer`**: `id` (BIGINT identity PK), `first_name`, `last_name`, `email` (`uq_customer_email`), `phone`, `status` (`ACTIVE`, `INACTIVE`, `SUSPENDED`, `CLOSED`), `created_at`, `updated_at`.
2. **`account`**: `id` (PK), `customer_id` (FK -> `customer.id` `ON DELETE RESTRICT`), `account_number` (`uq_account_number`), `account_type` (`CHECKING`, `SAVINGS`, `MONEY_MARKET`, `CERTIFICATE_OF_DEPOSIT`), `balance` (`NUMERIC(19,2)`, `>= 0.00`), `currency` (3-char ISO, default `'USD'`), `status` (`ACTIVE`, `DORMANT`, `FROZEN`, `CLOSED`), `version` (optimistic locking), timestamps.
3. **`bank_transaction`**: `id` (PK), `transaction_reference` (`uq_transaction_reference`), `idempotency_key` (`uq_transaction_idempotency_key`), `source_account_id`, `target_account_id`, `transaction_type` (`DEPOSIT`, `WITHDRAWAL`, `TRANSFER`), `amount` (`> 0.00`), `currency`, `status` (`PENDING`, `SUCCESS`, `FAILED`, `REVERSED`), `description`, timestamps, `chk_transaction_party_rules`.
4. **`transaction_audit`**: Immutable ledger (`transaction_id`, `account_id`, `action_type` `CREDIT`/`DEBIT`, `amount`, `balance_before`, `balance_after`, `chk_audit_math_consistency`).
5. **`failed_transaction`**: Dead-letter table (`transaction_reference`, `transaction_id`, `source_account_id`, `target_account_id`, `transaction_type`, `amount`, `error_code`, `error_message`, `failed_at`).

## Authentication Tables (`database/phase-8-auth-schema.sql`)
1. **`app_user`**: `id` (PK), `email` (`uq_app_user_email`, `chk_app_user_email_normalized`), `password_hash` (nullable only when `status <> 'ACTIVE'`), `role` (`ADMIN`, `CUSTOMER`), `customer_id` (`uq_app_user_customer`, FK -> `customer.id`, enforced null for `ADMIN` and non-null for `CUSTOMER`), `status` (`PENDING_ACTIVATION`, `ACTIVE`, `LOCKED`, `DISABLED`), `failed_login_attempts` (`>= 0`), `locked_until`, `token_version` (`>= 0`), `last_login_at`, timestamps.
2. **`customer_activation_token`**: `id` (PK), `user_id` (FK -> `app_user.id` `ON DELETE CASCADE`), `token_hash` (SHA-256 hex, `uq_activation_token_hash`), `expires_at`, `used_at`, `revoked_at`, `created_at`.
3. **`revoked_jwt`**: `jti` (PK), `expires_at`, `revoked_at`.

## Schema Readiness
- No new tables or schema modifications are needed for Customer Onboarding, Account Creation, Customer Login, Dashboard, Transactions, or Audit/Reports; all required tables, constraints, and indexes already exist and are validated by Hibernate (`ddl-auto=validate`).

## Feature 10 — SQL Reports & Query Performance Status
- **Implemented (`database/reports.sql`):**
  1. Top 10 Accounts by Transaction Volume (volume = completed `SUCCESS` transaction count; `UNION` over `source_account_id` and `target_account_id` so transfers count once per participating account without double-counting).
  2. Failed Transactions Grouped by Reason (aggregates `failed_transaction` by `error_code` plus unlinked `bank_transaction` rows with `status = 'FAILED'` deduplicated by `transaction_reference`).
  3. Daily Transaction Amount by Transaction Type (UTC day + `transaction_type` for `SUCCESS` transactions with nullable `:start_date` / `:end_date` filters).
  4. Accounts with More Than N Transactions (`HAVING COUNT(p.transaction_id) > :min_transactions`).
  5. Complete Transaction History for a Customer (`DISTINCT` transactions across all accounts owned by `:customer_id`, newest first, with optional date filters).
- **PostgreSQL `EXPLAIN (ANALYZE, BUFFERS)` Verification (`banking_db`, pgAdmin Query Tool, seed dataset):** Completed for 3 key reporting queries. No new indexes were added to `database/schema.sql` because measured execution times were `< 0.4 ms` on the current dataset and sequential scans are expected for small tables; existing indexes are retained and should be re-evaluated on larger datasets.

### Report 1: Top 10 Accounts by Transaction Volume

- Planning Time: `43.100 ms`
- Execution Time: `0.364 ms`
- Rows Returned: `10`
- Shared Buffer Hits: `10`
- Scan / Join / Aggregation / Sort: Sequential scans on `bank_transaction` (source & target), Hash Joins (`account`, `customer`), `HashAggregate`, `Quicksort` (`26 KB`)

Observation:
PostgreSQL performed sequential scans on `bank_transaction` for source and target account participation, combined `account` and `customer` via Hash Joins, grouped participation with `HashAggregate`, and sorted top 10 accounts with `Quicksort`. No additional index is justified by this execution plan alone.

### Report 3: Daily Transaction Amount by Type

- Test Date Range: `2026-01-01` to `2026-12-31` (UTC)
- Planning Time: `22.848 ms`
- Execution Time: `0.288 ms`
- Rows Scanned: `20`
- Rows Returned: `11`
- Scan Type: Sequential Scan
- Aggregation: `GroupAggregate`
- Sorting: `Quicksort` (`25 KB`)
- Shared Buffer Hits: `4`

Observation:
PostgreSQL performed a sequential scan on `bank_transaction`, filtered successful transactions by the specified date range, sorted the matching rows, and aggregated them by transaction date and transaction type. Given the small dataset, the sequential scan is reasonable. No additional index is recommended based on this execution plan.

### Report 5: Complete Transaction History for a Customer

- Customer ID: `1` (Alex Morgan)
- Planning Time: `0.873 ms`
- Execution Time: `0.391 ms`
- Rows Returned: `11`
- Scan Type: Sequential Scan
- Join Strategy: `Hash Join` and `Hash Left Join`
- Deduplication: `HashAggregate`
- Sorting: `Quicksort`
- Shared Buffer Hits: `5`

Observation:
PostgreSQL scanned `bank_transaction` and `account` records to identify transactions involving the selected customer's accounts. A `Nested Loop` checked source and target account ownership, `HashAggregate` removed duplicate transaction IDs, and `Hash Joins` retrieved transaction and account details. The final records were sorted by `created_at` and transaction ID. Execution time was low for the current dataset, and no additional index is recommended based on this plan alone.