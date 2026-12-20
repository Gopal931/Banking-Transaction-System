# Phase 7.4 – Failed Transaction Recording Test & Evidence Record

## Architecture & Behavior Verified

1. **`REQUIRES_NEW` Failure Recording:** `FailedTransactionService.recordFailure(...)` executes under `@Transactional(propagation = Propagation.REQUIRES_NEW)`, creating an independent PostgreSQL transaction after `TransactionService`'s `@Transactional` worker transaction has rolled back.
2. **Original Transaction Rollback & Independent Commit:** On `InsufficientFundsException`, `ConflictException` (`FROZEN` account), `ResourceNotFoundException` (`NULL` FK), and failed transfers, account balances remain unchanged, zero `bank_transaction` / `transaction_audit` rows are created, and the `failed_transaction` row is committed and queryable.
3. **Original Exception Preservation:** `IdempotentTransactionService.recordFailureSafely(...)` wraps `FailedTransactionService.recordFailure(...)` in an outer `try/catch (RuntimeException)` so even commit-time persistence failures cannot mask the original banking exception.
4. **Exclusions:** Successful idempotent replays, `409 Conflict` payload-mismatch rejections, duplicate-key race recoveries resolved via replay, invalid (`null` / `<= 0`) amounts, and `TransactionTimeoutException` do not create `failed_transaction` records.
5. **Sanitization:** Predefined error codes (`INSUFFICIENT_FUNDS`, `ACCOUNT_CONFLICT`, `ACCOUNT_NOT_FOUND`, `INVALID_REQUEST`, `EXECUTOR_SATURATED`, `INTERNAL_ERROR`) and static messages are persisted without raw exception messages, SQL, credentials, or stack traces.

---

## Verified Test Results

### 1. PostgreSQL Integration Run (Verified `19:21:40–19:21:42`, `DB_PASSWORD` configured)
| Test Class | Tests Run | Failures | Errors | Skipped | Time Elapsed |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.newgen.banking.service.FailedTransactionRollbackIntegrationTest` | 6 | 0 | 0 | 0 | 1.107 s |
| `com.newgen.banking.service.ConcurrentTransactionProcessorIntegrationTest` | 8 | 0 | 0 | 0 | 7.999 s |
| `com.newgen.banking.service.IdempotencyIntegrationTest` | 7 | 0 | 0 | 0 | 0.367 s |
| **PostgreSQL Integration Subtotal** | **21** | **0** | **0** | **0** | **BUILD SUCCESS** |

### 2. Full Non-DB Unit Test Regression (`-Dtest=!*IntegrationTest,!*RepositoryTest,!*Benchmark*`)
- **Tests run:** 88
- **Failures:** 0
- **Errors:** 0
- **Skipped:** 0
- **Build result:** `BUILD SUCCESS` (`16.692 s`)

> **Environment Note:** `DB_PASSWORD` is not set in the agent shell environment, so the full Maven regression in this shell was scoped to all non-DB unit tests (`88/88` passed) to avoid overwriting the `19:21:40–19:21:42` PostgreSQL Surefire reports. `TransactionBenchmarkRunnerTest` is intentionally gated behind `-DrunBenchmark=true`. Raw Maven console output from the external `19:21` PostgreSQL run was not saved as a separate file and is not fabricated here; the matching Surefire TXT and XML reports are preserved verbatim.

---

## Preserved Evidence Files

- `test-record.md`
- `com.newgen.banking.service.FailedTransactionServiceTest.txt` / `TEST-com.newgen.banking.service.FailedTransactionServiceTest.xml`
- `com.newgen.banking.service.FailedTransactionRollbackIntegrationTest.txt` / `TEST-com.newgen.banking.service.FailedTransactionRollbackIntegrationTest.xml`
- `com.newgen.banking.service.ConcurrentTransactionProcessorIntegrationTest.txt` / `TEST-com.newgen.banking.service.ConcurrentTransactionProcessorIntegrationTest.xml`
- `com.newgen.banking.service.IdempotencyIntegrationTest.txt` / `TEST-com.newgen.banking.service.IdempotencyIntegrationTest.xml`
- `com.newgen.banking.controller.TransactionControllerTest.txt` / `TEST-com.newgen.banking.controller.TransactionControllerTest.xml`
- `com.newgen.banking.exception.GlobalExceptionHandlerTest.txt` / `TEST-com.newgen.banking.exception.GlobalExceptionHandlerTest.xml`
- `com.newgen.banking.service.ConcurrentTransactionProcessorTest.txt` / `TEST-com.newgen.banking.service.ConcurrentTransactionProcessorTest.xml`
