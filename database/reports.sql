-- ============================================================================
-- Banking Transaction Processing System - Mandatory SQL Reports
-- File: database/reports.sql
-- Database: PostgreSQL 14+
-- Notes:
--   * Transaction volume is defined as transaction count (completed SUCCESS
--     transactions in which an account participated).
--   * Transfers are counted once for the source account and once for the target
--     account without double-counting within an individual account.
--   * Failed transactions are deduplicated across failed_transaction and
--     bank_transaction (status = 'FAILED') using transaction_reference.
--   * Parameter placeholders (:min_transactions, :customer_id, :start_date,
--     :end_date) follow standard named-parameter syntax (e.g. JDBC / psql).
-- ============================================================================

-- ----------------------------------------------------------------------------
-- Report 1: Top 10 Accounts by Transaction Volume
-- Definition: Transaction volume = count of distinct SUCCESS transactions in
-- which each account participated (as source_account_id or target_account_id).
-- Uses UNION on (account_id, transaction_id, amount) so transfers count once
-- per participating account and are never double-counted within one account.
-- ----------------------------------------------------------------------------
WITH account_tx_participation AS (
    SELECT source_account_id AS account_id, id AS transaction_id, amount
    FROM bank_transaction
    WHERE status = 'SUCCESS'
      AND source_account_id IS NOT NULL
    UNION
    SELECT target_account_id AS account_id, id AS transaction_id, amount
    FROM bank_transaction
    WHERE status = 'SUCCESS'
      AND target_account_id IS NOT NULL
)
SELECT
    a.id AS account_id,
    a.account_number,
    a.account_type,
    a.status AS account_status,
    c.id AS customer_id,
    c.first_name || ' ' || c.last_name AS customer_name,
    COUNT(p.transaction_id) AS transaction_volume_count,
    COALESCE(SUM(p.amount), 0.00) AS total_transaction_amount
FROM account a
JOIN customer c ON c.id = a.customer_id
LEFT JOIN account_tx_participation p ON p.account_id = a.id
GROUP BY a.id, a.account_number, a.account_type, a.status, c.id, c.first_name, c.last_name
ORDER BY transaction_volume_count DESC, total_transaction_amount DESC, a.id ASC
LIMIT 10;


-- ----------------------------------------------------------------------------
-- Report 2: Failed Transactions Grouped by Reason
-- Aggregates failed operations by error_code from failed_transaction and
-- includes any unlinked bank_transaction rows with status = 'FAILED' whose
-- transaction_reference is not already present in failed_transaction.
-- ----------------------------------------------------------------------------
WITH unified_failures AS (
    SELECT
        ft.error_code AS failure_reason,
        ft.amount,
        ft.failed_at AS occurred_at
    FROM failed_transaction ft
    UNION ALL
    SELECT
        'TRANSACTION_FAILED' AS failure_reason,
        bt.amount,
        bt.created_at AS occurred_at
    FROM bank_transaction bt
    WHERE bt.status = 'FAILED'
      AND NOT EXISTS (
          SELECT 1
          FROM failed_transaction ft
          WHERE ft.transaction_reference = bt.transaction_reference
      )
)
SELECT
    failure_reason,
    COUNT(*) AS failure_count,
    COALESCE(SUM(amount), 0.00) AS total_attempted_amount,
    MAX(occurred_at) AS latest_failure_at
FROM unified_failures
GROUP BY failure_reason
ORDER BY failure_count DESC, total_attempted_amount DESC, failure_reason ASC;


-- ----------------------------------------------------------------------------
-- Report 3: Daily Transaction Amount by Transaction Type
-- Summarizes completed (SUCCESS) transaction count and monetary amount per
-- UTC day and transaction_type (DEPOSIT, WITHDRAWAL, TRANSFER).
-- Parameters:
--   :start_date (DATE, nullable) - inclusive UTC start date
--   :end_date   (DATE, nullable) - inclusive UTC end date
-- ----------------------------------------------------------------------------
SELECT
    CAST(bt.created_at AT TIME ZONE 'UTC' AS date) AS transaction_date,
    bt.transaction_type,
    COUNT(*) AS transaction_count,
    COALESCE(SUM(bt.amount), 0.00) AS total_amount
FROM bank_transaction bt
WHERE bt.status = 'SUCCESS'
  AND (:start_date::date IS NULL OR bt.created_at >= ((:start_date::date)::timestamp AT TIME ZONE 'UTC'))
  AND (:end_date::date IS NULL OR bt.created_at < (((:end_date::date + 1)::timestamp) AT TIME ZONE 'UTC'))
GROUP BY CAST(bt.created_at AT TIME ZONE 'UTC' AS date), bt.transaction_type
ORDER BY transaction_date DESC, bt.transaction_type ASC;


-- ----------------------------------------------------------------------------
-- Report 4: Accounts with More Than N Transactions
-- Lists accounts whose completed (SUCCESS) transaction count exceeds
-- :min_transactions, counting each transfer once per participating account.
-- Parameters:
--   :min_transactions (BIGINT, required, e.g. 5)
-- ----------------------------------------------------------------------------
WITH account_tx_participation AS (
    SELECT source_account_id AS account_id, id AS transaction_id, amount
    FROM bank_transaction
    WHERE status = 'SUCCESS'
      AND source_account_id IS NOT NULL
    UNION
    SELECT target_account_id AS account_id, id AS transaction_id, amount
    FROM bank_transaction
    WHERE status = 'SUCCESS'
      AND target_account_id IS NOT NULL
)
SELECT
    a.id AS account_id,
    a.account_number,
    a.account_type,
    a.status AS account_status,
    a.balance,
    a.currency,
    c.id AS customer_id,
    c.first_name || ' ' || c.last_name AS customer_name,
    COUNT(p.transaction_id) AS transaction_count,
    COALESCE(SUM(p.amount), 0.00) AS total_transaction_amount
FROM account a
JOIN customer c ON c.id = a.customer_id
JOIN account_tx_participation p ON p.account_id = a.id
GROUP BY a.id, a.account_number, a.account_type, a.status, a.balance, a.currency,
         c.id, c.first_name, c.last_name
HAVING COUNT(p.transaction_id) > :min_transactions
ORDER BY transaction_count DESC, total_transaction_amount DESC, a.id ASC;


-- ----------------------------------------------------------------------------
-- Report 5: Complete Transaction History for a Customer
-- Retrieves all transactions across all accounts owned by :customer_id
-- (matching either source_account_id or target_account_id) without duplicating
-- internal transfers between two accounts owned by the same customer.
-- Parameters:
--   :customer_id (BIGINT, required)
--   :start_date  (DATE, nullable)
--   :end_date    (DATE, nullable)
-- ----------------------------------------------------------------------------
WITH customer_transactions AS (
    SELECT DISTINCT bt.id
    FROM bank_transaction bt
    JOIN account a ON (bt.source_account_id = a.id OR bt.target_account_id = a.id)
    WHERE a.customer_id = :customer_id
      AND (:start_date::date IS NULL OR bt.created_at >= ((:start_date::date)::timestamp AT TIME ZONE 'UTC'))
      AND (:end_date::date IS NULL OR bt.created_at < (((:end_date::date + 1)::timestamp) AT TIME ZONE 'UTC'))
)
SELECT
    bt.id AS transaction_id,
    bt.transaction_reference,
    bt.transaction_type,
    bt.status,
    bt.amount,
    bt.currency,
    bt.description,
    sa.account_number AS source_account_number,
    ta.account_number AS target_account_number,
    bt.created_at
FROM customer_transactions ct
JOIN bank_transaction bt ON bt.id = ct.id
LEFT JOIN account sa ON sa.id = bt.source_account_id
LEFT JOIN account ta ON ta.id = bt.target_account_id
ORDER BY bt.created_at DESC, bt.id DESC;
