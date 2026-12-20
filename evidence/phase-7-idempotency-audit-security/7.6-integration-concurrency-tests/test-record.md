# Step 7.6 – Integration & Concurrency Test Record

## Verified Execution Summary

### 1. Targeted Tests (PostgreSQL-enabled)
- `ConcurrentTransactionProcessorIntegrationTest`: **10 run, 0 failures, 0 errors, 0 skipped** (`1.734 s`)
- `IdempotencyIntegrationTest`: **7 run, 0 failures, 0 errors, 0 skipped** (`0.600 s`)
- `GlobalExceptionHandlerTest`: **9 run, 0 failures, 0 errors, 0 skipped** (`0.110 s`)
- **Total:** **26 tests, 0 failures, 0 errors, 0 skipped** — **`BUILD SUCCESS`**

### 2. Full Backend Regression (PostgreSQL-enabled, `19:42`)
- **Total tests:** 168
- **Passed:** 167
- **Failures:** 0
- **Errors:** 0
- **Skipped:** 1 (expected)
- **Build result:** `BUILD SUCCESS`
- **Total time:** `18.940 seconds`
- **Expected skip:** `TransactionBenchmarkRunnerTest` was skipped because `-DrunBenchmark=true` was not supplied (the 50,000-transaction benchmark was already executed separately in Phase 6).

> **Note on Console Output:** Raw Maven console output from the external PostgreSQL-enabled runs was not saved to a separate log file and is not fabricated here. All matching Surefire `.txt` and `.xml` reports (`19:42`) are preserved verbatim in this folder and `surefire-reports/`.

---

## Newly Added Test Cases Verified in Surefire XML

1. **`testConcurrentDuplicateTransferIdempotencyKeyExecutesOnce`** (`0.093 s`, passed):
   - Two simultaneous identical `TransferRequest`s (`450.00`) sharing the same `Idempotency-Key` through `IdempotentTransactionService` and `ConcurrentTransactionProcessor`.
   - Verified both callers received the same `transactionId` and `transactionReference` (`1` non-replayed, `1` replayed), `1` `TRANSFER` `bank_transaction` row, `2` `transaction_audit` rows (`DEBIT` + `CREDIT`), `1550.00` source / `1450.00` target balances, and `0` `failed_transaction` rows.
2. **`testRealSpringMvcTypeMismatchReturns400Safely`** (`0.006 s`, passed):
   - Real `@SpringBootTest` `MockMvc` request `GET /api/transactions/not-a-number` routed through `TransactionController` and `GlobalExceptionHandler`.
   - Verified HTTP `400 Bad Request`, `ErrorResponse` JSON (`timestamp`, `status=400`, `error="Bad Request"`, `message="Invalid request parameter or path variable"`), and absence of `NumberFormatException`, `jdbc:`, or `SELECT`.

---

## Preserved Files

- `test-record.md`
- `cleanup-verification.md`
- `com.newgen.banking.service.ConcurrentTransactionProcessorIntegrationTest.txt` / `TEST-com.newgen.banking.service.ConcurrentTransactionProcessorIntegrationTest.xml`
- `com.newgen.banking.service.IdempotencyIntegrationTest.txt` / `TEST-com.newgen.banking.service.IdempotencyIntegrationTest.xml`
- `com.newgen.banking.exception.GlobalExceptionHandlerTest.txt` / `TEST-com.newgen.banking.exception.GlobalExceptionHandlerTest.xml`
- `surefire-reports/` (all 62 `.txt` and `.xml` full-regression reports)
