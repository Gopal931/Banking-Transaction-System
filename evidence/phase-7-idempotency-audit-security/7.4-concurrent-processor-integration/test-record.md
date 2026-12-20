# Phase 7.4 – Concurrent Transaction Processor Integration Test Record

## Execution Summary

- **Date:** 2026-11-30 (18:19 IST)
- **Database:** Live PostgreSQL (`banking_db`)
- **Command:** `.\mvnw.cmd test "-Dtest=ConcurrentTransactionProcessorIntegrationTest,ConcurrencyAndDeadlockIntegrationTest,IdempotencyIntegrationTest"`
- **Tests run:** 18
- **Failures:** 0
- **Errors:** 0
- **Skipped:** 0
- **Build result:** `BUILD SUCCESS`
- **Total time:** 12.763 seconds

> **Note on Console Output:** The raw Maven console output was executed externally and was not saved to a separate console log file; it is therefore not fabricated or reconstructed here. The matching Surefire TXT and XML reports generated at `18:19:50–18:19:52` are preserved verbatim in this folder.

---

## Per-Class Surefire Breakdown

| Test Class | Tests Run | Failures | Errors | Skipped | Time Elapsed |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.newgen.banking.service.ConcurrentTransactionProcessorIntegrationTest` | 8 | 0 | 0 | 0 | 1.896 s |
| `com.newgen.banking.service.ConcurrencyAndDeadlockIntegrationTest` | 3 | 0 | 0 | 0 | 7.266 s |
| `com.newgen.banking.service.IdempotencyIntegrationTest` | 7 | 0 | 0 | 0 | 0.363 s |
| **Total** | **18** | **0** | **0** | **0** | **12.763 s (Maven total)** |

---

## Verified Scenarios

### 1. `ConcurrentTransactionProcessorIntegrationTest` (8 tests)
Exercises the full production path (`TransactionController` → `IdempotentTransactionService` → `ConcurrentTransactionProcessor` → Spring-managed `transactionExecutor` → `TransactionService` → PostgreSQL):
1. Concurrent deposits (`6 x 250.00` on `1000.00`) preserve exact final balance (`2500.00`), transaction rows, and audit records.
2. Concurrent withdrawals (`5 x 300.00` on `1000.00`) never produce a negative balance (`100.00` final, 3 `SUCCESS`, 2 `InsufficientFundsException`).
3. Mandatory simultaneous withdrawal scenario (`7000.00` and `5000.00` on `10000.00`) allows exactly one withdrawal and rejects the other with `InsufficientFundsException`.
4. Concurrent bidirectional transfers (`4` `A->B` + `4` `B->A`) preserve total balance (`10000.00`) without deadlock.
5 & 6. Concurrent identical requests sharing `Idempotency-Key` create a single transaction and replay the original result.
7. Concurrent conflicting HTTP requests sharing `Idempotency-Key` return `201 Created` and `409 Conflict` with only one committed transaction.
8. Real `transactionExecutor` saturation (4 workers + 100 queued tasks) returns `503 Service Unavailable`.
9. Bounded processor timeout returns `504 Gateway Timeout` with the status-check warning (`"Transaction processing timed out. Please check transaction status before retrying."`) without falsely claiming DB rollback.

### 2. `ConcurrencyAndDeadlockIntegrationTest` (3 tests)
- Direct `TransactionService` concurrent withdrawals (`7000.00` and `5000.00` on `10000.00`), concurrent deposits, and bidirectional transfer deadlock prevention.

### 3. `IdempotencyIntegrationTest` (7 tests)
- Idempotent deposit/withdrawal/transfer replay, payload-mismatch `409 Conflict`, invalid/missing `Idempotency-Key`, concurrent duplicate-key race recovery via `uq_transaction_idempotency_key`, and failed-transaction key non-reservation.

---

## Preserved Files in This Folder

- `com.newgen.banking.service.ConcurrentTransactionProcessorIntegrationTest.txt`
- `TEST-com.newgen.banking.service.ConcurrentTransactionProcessorIntegrationTest.xml`
- `com.newgen.banking.service.ConcurrencyAndDeadlockIntegrationTest.txt`
- `TEST-com.newgen.banking.service.ConcurrencyAndDeadlockIntegrationTest.xml`
- `com.newgen.banking.service.IdempotencyIntegrationTest.txt`
- `TEST-com.newgen.banking.service.IdempotencyIntegrationTest.xml`
- `test-record.md`
