# Technical Design Document — Banking Transaction Processing System

**Related Documentation:**
- [System Architecture](../architecture.md)
- [Entity Relationship (ER) Diagram](../er-diagram.md)

---

## 1. System Overview

### Purpose
The **Banking Transaction Processing System** is an educational full-stack banking simulation designed to process deposits, withdrawals, and account-to-account transfers safely under concurrency, while maintaining strict data integrity, customer isolation, auditability, and operational reporting.

### Main Features
- **Stateless JWT Authentication & RBAC:** Separate Admin and Customer login flows (`/api/auth/admin/login`, `/api/auth/customer/login`), BCrypt password hashing (strength 12), failed-attempt account lockout, and logout token revocation (`revoked_jwt`).
- **Customer Activation Workflow:** Admin-triggered one-time activation invitations (`customer_activation_token`) delivered via SMTP (`Spring Mail` / Mailpit) for customer password setup.
- **Customer & Account Administration:** Admin CRUD/search for customers and accounts, account status lifecycle management (`ACTIVE`, `DORMANT`, `FROZEN`, `CLOSED`), global transaction search, analytics dashboard, and SQL reports.
- **Customer Banking Operations:** Self-service account inspection, paginated transaction history, deposits, withdrawals, and fund transfers.
- **Concurrency, Idempotency & Auditing:** Pessimistic row-level locking, ascending lock ordering, `Idempotency-Key` replay/conflict handling, immutable `transaction_audit` ledger entries, and `REQUIRES_NEW` `failed_transaction` logging.

### Technology Stack & Layer Interaction
- **Frontend (`frontend/`):** React 19, Vite, Material UI, React Router, and Axios (`frontend/src/services/api.js`) communicating with the backend via REST JSON APIs (`Authorization: Bearer <token>` and `Idempotency-Key` headers).
- **Backend (`backend/`):** Java 25, Spring Boot 3.4.5, Spring Security, Spring Data JPA / Hibernate (`ddl-auto=validate`), Spring JDBC (`NamedParameterJdbcTemplate`), JJWT 0.12.6, and HikariCP (`BankingHikariPool`, `maximum-pool-size=10`).
- **Database (`database/`):** PostgreSQL (`banking_db`) enforcing relational integrity, check constraints, and unique indexes.

---

## 2. Transaction Processing

All monetary operations enter through `TransactionController` (`/api/transactions/deposit`, `/withdraw`, `/transfer`), pass through `OwnershipAuthorizationService` (`@PreAuthorize`), `IdempotentTransactionService`, and `ConcurrentTransactionProcessor`, and execute inside `TransactionService`:

- **Deposits (`executeDeposit`):**
  1. Validates that the amount is non-null and positive (`> 0.00`, scaled to 2 decimal places).
  2. Acquires a pessimistic write lock on the target account and verifies its status is `ACTIVE`.
  3. Adds the amount to `account.balance`, saves the updated account, inserts one `DEPOSIT` row in `bank_transaction` (`source_account_id = NULL`, `target_account_id = account.id`, `status = 'SUCCESS'`), and inserts one `CREDIT` row in `transaction_audit`.
- **Withdrawals (`executeWithdraw`):**
  1. Validates positive amount and acquires a pessimistic write lock on the source account (`ACTIVE` status check).
  2. Verifies `previousBalance.compareTo(amount) >= 0`; otherwise throws `InsufficientFundsException`.
  3. Deducts the amount, saves the account, inserts one `WITHDRAWAL` row in `bank_transaction` (`source_account_id = account.id`, `target_account_id = NULL`, `status = 'SUCCESS'`), and inserts one `DEBIT` row in `transaction_audit`.
- **Account-to-Account Transfers (`executeTransfer`):**
  1. Validates positive amount and rejects same-account transfers (`sourceAccountId.equals(targetAccountId)`).
  2. Locks both accounts in **ascending account-ID order** (`firstLockId = min(sourceId, targetId)`, `secondLockId = max(sourceId, targetId)`), validates both are `ACTIVE`, and verifies both share the same currency.
  3. Checks sufficient funds on the source account, updates both balances atomically, inserts one `TRANSFER` row in `bank_transaction`, and inserts two `transaction_audit` rows (`DEBIT` for source, `CREDIT` for target).
- **Transaction History & Audit Records:**
  - `bank_transaction` stores the primary transaction record (`TXN-YYYYMMDD-<UUID>`), referenced by `GET /api/accounts/{accountId}/transactions` and `GET /api/transactions`.
  - `transaction_audit` stores immutable `balance_before` and `balance_after` snapshots enforced by PostgreSQL constraint `chk_audit_math_consistency`.

---

## 3. Concurrency Control and Database Locking

### Why Concurrent Transactions Create Problems
Without locking, two threads reading an account's balance at the same time can both see sufficient funds (a **check-then-act race condition** or **lost update**), causing double spending or a negative balance. Bidirectional transfers (`A -> B` and `B -> A` simultaneously) can also **deadlock** if threads acquire locks in opposite orders.

### Pessimistic Locking (`SELECT ... FOR UPDATE`) & Deadlock Prevention
- `AccountRepository.findByIdForUpdate(Long id)` is annotated with `@Lock(LockModeType.PESSIMISTIC_WRITE)`.
- In PostgreSQL, Hibernate translates this into `SELECT ... FOR UPDATE`, which places an exclusive row lock on the selected `account` row until the `@Transactional` method commits or rolls back.
- Any second thread requesting a lock on the same account row blocks at the database level until the first thread finishes.
- For transfers, `TransactionService.executeTransfer` always locks `Math.min(sourceId, targetId)` before `Math.max(sourceId, targetId)`, eliminating circular wait conditions and preventing deadlocks.

### Practical Example: Simultaneous Withdrawals
Suppose an account has an opening balance of **10,000.00**, and two threads arrive concurrently:
- **Thread A:** Withdraw **7,000.00**
- **Thread B:** Withdraw **5,000.00**

```mermaid
sequenceDiagram
    participant A as "Thread A (7,000)"
    participant B as "Thread B (5,000)"
    participant DB as "PostgreSQL (account row = 10,000)"

    A->>DB: "BEGIN; SELECT ... FOR UPDATE (acquires row lock)"
    B->>DB: "BEGIN; SELECT ... FOR UPDATE (blocks waiting for lock)"
    A->>DB: "Check 10,000 >= 7,000 -> UPDATE balance = 3,000; COMMIT"
    DB-->>B: "Lock released; Thread B reads committed balance = 3,000"
    B->>B: "Check 3,000 >= 5,000 -> FAILS (InsufficientFundsException)"
    B->>DB: "ROLLBACK (balance stays 3,000.00)"
```

Because Thread B reads the committed `3,000.00` balance after Thread A commits, Thread B is rejected with `InsufficientFundsException`. The final balance remains `3,000.00` (non-negative), reinforced by PostgreSQL's `chk_account_balance CHECK (balance >= 0.00)`.

---

## 4. Idempotency and Duplicate Prevention

### Purpose
Network timeouts, lost HTTP responses, or accidental double-clicks can cause clients to retry the same financial request. Without idempotency, a retried deposit or transfer would execute twice.

### `Idempotency-Key` Lifecycle & Handling
- **Frontend:** `AccountOperationDialog.jsx` and `CustomerTransferPage.jsx` generate a key via `crypto.randomUUID()` once per logical transaction and store it in React state. Retrying after a timeout or network error reuses the same key; changing form fields or completing a transaction generates a new key.
- **Validation (`IdempotentTransactionService.validateAndNormalizeKey`):** If provided, the `Idempotency-Key` header is trimmed and must be non-blank and `<= 128` characters (`400 Bad Request` otherwise). If omitted (`null`), the request executes as a normal non-idempotent transaction.
- **Sequential Duplicate (Same Key + Identical Payload):** `findByIdempotencyKey(key)` finds the existing `BankTransaction`, verifies `transactionType`, `sourceAccountId`, `targetAccountId`, `amount`, and normalized `description` match (`matchesPayload`), and returns the original `TransactionResponse` with HTTP `200 OK` without modifying any balance.
- **Payload Mismatch (Same Key + Different Payload):** `resolveReplay` throws `ConflictException` (HTTP `409 Conflict`).
- **Concurrent Duplicate Requests & Database Uniqueness:** `database/schema.sql` defines `CONSTRAINT uq_transaction_idempotency_key UNIQUE (idempotency_key)` on `bank_transaction`. If two simultaneous requests with the same key both pass the initial lookup, PostgreSQL allows only one insert to commit; the losing thread receives `DataIntegrityViolationException`, rolls back its worker transaction completely, and `IdempotentTransactionService` catches the exception, loads the committed winner, and replays (`200 OK`) or returns `409 Conflict`.

---

## 5. Database Transactions and Rollback

- **`@Transactional` Boundaries:** `TransactionService.deposit`, `withdraw`, and `transfer` run inside Spring's `@Transactional` boundary. All balance updates (`account`), transaction inserts (`bank_transaction`), and ledger entries (`transaction_audit`) share the same database transaction.
- **Atomic Rollback on Failure:** If any runtime exception occurs during a withdrawal or transfer (for example, `InsufficientFundsException` after validating the source account or a `ConflictException` when the target account is `FROZEN`), Spring rolls back the entire transaction—neither account's balance changes and no `bank_transaction` or `transaction_audit` rows are committed.
- **Independent Failure Persistence (`REQUIRES_NEW`):** `IdempotentTransactionService` is intentionally **non-transactional**. When `ConcurrentTransactionProcessor.execute(...)` throws an exception and `TransactionService`'s transaction has already rolled back, `IdempotentTransactionService.recordFailureSafely(...)` invokes `FailedTransactionService.recordFailure(...)`, which runs under `@Transactional(propagation = Propagation.REQUIRES_NEW)` to commit a `failed_transaction` row independently.

---

## 6. Failure Handling and Auditing

- **Persisted Failure Records:** `FailedTransactionService` writes to `failed_transaction` with a `TXN-FAIL-YYYYMMDD-<UUID>` reference, account references (`NULL` if an account does not exist), `transaction_type`, `amount`, `failed_at`, and sanitized `error_code` / `error_message` (without leaking SQL, credentials, or stack traces):
  - Insufficient funds -> `INSUFFICIENT_FUNDS`
  - Inactive/frozen account -> `ACCOUNT_CONFLICT`
  - Missing account -> `ACCOUNT_NOT_FOUND` (with `NULL` foreign key)
  - Service-level business validation (`InvalidRequestException`, e.g., currency mismatch) -> `INVALID_REQUEST`
  - Bounded executor saturation (`RejectedExecutionException`) -> `EXECUTOR_SATURATED`
  - Unexpected runtime exceptions -> `INTERNAL_ERROR`
- **Intentionally Excluded Rejections (Not Persisted to `failed_transaction`):**
  1. Controller DTO Bean Validation failures (`@Valid` errors such as missing fields or `null`/`0`/negative amounts, rejected by `GlobalExceptionHandler` before reaching `IdempotentTransactionService`, and constrained by `chk_failed_tx_amount CHECK (amount > 0.00)`).
  2. `TransactionTimeoutException` (logged as `TIMEOUT_UNCERTAIN` rather than a confirmed failure).
  3. `409 Conflict` idempotency payload mismatches and duplicate-key race recoveries resolved via replay.
  4. Authentication/authorization rejections (`401` / `403` in Spring Security before controller execution).

---

## 7. Testing and Verification

The following results are verified from preserved Surefire reports and test records under `evidence/`:

| Test Class | Scope | Verified Result | Evidence Source |
| :--- | :--- | :--- | :--- |
| `ConcurrencyAndDeadlockIntegrationTest` | Concurrent `7000` + `5000` withdrawals on `10000` balance, concurrent deposits, bidirectional transfers | `3 run, 0 failures, 0 errors, 0 skipped` (`10.93 s`) | [5.5.2 test-record.md](../../evidence/phase-5/5.5-concurrency/5.5.2-multithreaded-tests/test-record.md) |
| `IdempotencyIntegrationTest` | Sequential/concurrent duplicate `Idempotency-Key` replay, `409` conflict, invalid keys, failure non-reservation | `7 run, 0 failures, 0 errors, 0 skipped` (`0.600 s`) | [7.6 IdempotencyIntegrationTest.txt](../../evidence/phase-7-idempotency-audit-security/7.6-integration-concurrency-tests/com.newgen.banking.service.IdempotencyIntegrationTest.txt) |
| `ConcurrentTransactionProcessorIntegrationTest` | Concurrent transfers with shared key, `409` HTTP concurrency, executor saturation `503` | `10 run, 0 failures, 0 errors, 0 skipped` (`1.734 s`) | [7.6 test-record.md](../../evidence/phase-7-idempotency-audit-security/7.6-integration-concurrency-tests/test-record.md) |
| `DepositWithdrawalRollbackIntegrationTest` | Rollback on insufficient funds / invalid state | `4 run, 0 failures, 0 errors, 0 skipped` (`16.42 s`) | [5.4.2 txt](../../evidence/phase-5/5.4-rollback-testing/5.4.2-deposit-withdrawal-rollback/com.newgen.banking.service.DepositWithdrawalRollbackIntegrationTest.txt) |
| `TransferRollbackIntegrationTest` | Atomic rollback of both transfer accounts | `2 run, 0 failures, 0 errors, 0 skipped` (`15.27 s`) | [5.4.3 txt](../../evidence/phase-5/5.4-rollback-testing/5.4.3-transfer-rollback/com.newgen.banking.service.TransferRollbackIntegrationTest.txt) |
| `FailedTransactionServiceTest` | Sanitized error mapping, exception preservation, timeout/invalid-amount exclusions | `9 run, 0 failures, 0 errors, 0 skipped` (`1.555 s`) | [7.4 FailedTransactionServiceTest.txt](../../evidence/phase-7-idempotency-audit-security/7.4-failed-transaction-recording/com.newgen.banking.service.FailedTransactionServiceTest.txt) |
| `FailedTransactionRollbackIntegrationTest` | `REQUIRES_NEW` persistence of `failed_transaction` after primary rollback | `6 run, 0 failures, 0 errors, 0 skipped` (`1.107 s`) | [7.4 FailedTransactionRollbackIntegrationTest.txt](../../evidence/phase-7-idempotency-audit-security/7.4-failed-transaction-recording/com.newgen.banking.service.FailedTransactionRollbackIntegrationTest.txt) |
| `AdminReportsControllerTest` | All 5 admin SQL report endpoints, empty results, `400`/`404` validation | `3 run, 0 failures, 0 errors, 0 skipped` (`11.275 s`) | [phase-8 test-record.md](../../evidence/phase-8-customer-frontend/admin-login-integration/test-record.md) |
| `SecurityOwnershipIntegrationTest` | Multi-tenant ownership, `401`/`403`/`200` RBAC, admin search/analytics/reports against PostgreSQL | `8 run, 0 failures, 0 errors` (user-verified locally) | [phase-8 test-record.md](../../evidence/phase-8-customer-frontend/admin-login-integration/test-record.md) |

---

## 8. Design Decisions and Limitations

- **Pessimistic Locking over Pure Optimistic Locking:** `TransactionService` uses `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) rather than relying solely on `Account.version` optimistic retries so high-contention concurrent withdrawals serialize deterministically without retry storms.
- **Database-Side Analytics & Reports:** `AdminAnalyticsRepository` and `AdminReportsRepository` use `NamedParameterJdbcTemplate` for SQL aggregations rather than loading full entity tables into JVM memory.
- **Benchmark & Pool Sizing Limitation:** `application.properties` sets `spring.datasource.hikari.maximum-pool-size=10`. In the 50,000-transaction benchmark ([bottleneck-analysis.md](../../evidence/phase-6-concurrency/6.6.2-performance-benchmark/bottleneck-analysis.md)), throughput peaked at `2,163.25 TPS` at `10` workers and dropped `~9.48%` to `1,958.25 TPS` at `20` workers with `10` threads awaiting a connection. Additionally, `HikariPoolMXBean` was sampled at `50 ms` intervals and direct PostgreSQL lock/WAL counters were not captured.
- **Audit Scope Limitations:** As noted in Section 6, controller-level `@Valid` rejections, `401`/`403` security rejections, `409` idempotency conflicts, and `TransactionTimeoutException`s are intentionally not written to `failed_transaction`. Also, `FailedTransaction.java` does not map `transaction_id` in JPA (`schema.sql` defines it as nullable), so reporting queries deduplicate via `transaction_reference`.
- **Frontend Testing Limitation:** React pages are verified via ESLint, Vite production builds, and live browser testing; there is no automated Jest/Vitest frontend unit test suite.
