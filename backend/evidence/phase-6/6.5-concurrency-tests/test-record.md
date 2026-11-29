# Phase 6 – Step 6.5: Batch Concurrency & Logging Security Test Evidence

## 1. Test Classes & Results

### A. `BatchTransactionServiceTest` (Unit Tests)
- **Source:** `backend/src/test/java/com/newgen/banking/service/BatchTransactionServiceTest.java`
- **Command:** `.\backend\mvnw.cmd -f backend\pom.xml test -Dtest=BatchTransactionServiceTest`
- **Tests run:** `8`
- **Failures:** `0`
- **Errors:** `0`
- **Skipped:** `0`
- **Time elapsed:** `1.925 s` (Surefire) / `9.404 s` (Maven total)
- **Build status:** **`BUILD SUCCESS`**
- **Key additions in Step 6.5:**
  - `testCompletableFutureExecutorRejectionHandledPerItem`: Verifies `processBatchAsync(...)` handles `RejectedExecutionException` per item with `EXECUTOR_REJECTED`, `FAILED` status, and no false success.
  - `testUnexpectedExceptionReturnsSafeMessage`: Uses Logback `ListAppender<ILoggingEvent>` on `BatchTransactionService`'s logger with a synthetic `RuntimeException` containing `password=secret` and `JDBC`. Verified that:
    - Synthetic sensitive markers (`password=secret`, `JDBC`) are absent from all captured log events.
    - No stack trace / `ThrowableProxy` is attached (`getThrowableProxy() == null`).
    - Safe structured metadata (`errorCategory=INTERNAL_ERROR`, `exceptionType=RuntimeException`) is logged.

### B. `BatchTransactionServiceIntegrationTest` (PostgreSQL Integration Tests)
- **Source:** `backend/src/test/java/com/newgen/banking/service/BatchTransactionServiceIntegrationTest.java`
- **Tests run:** `5`
- **Failures:** `0`
- **Errors:** `0`
- **Skipped:** `0`
- **Time elapsed:** `8.185 s` (Surefire)
- **Database:** PostgreSQL (`jdbc:postgresql://localhost:5432/banking_db`)
- **Key additions in Step 6.5.2:**
  - `testSimultaneousBatchSubmissionsPreserveIsolationAndBalancesInPostgres`: Two concurrent caller threads simultaneously invoke `processBatch(...)` and `processBatchAsync(...)` on overlapping temporary accounts (`2250.00` and `1100.00` verified in PostgreSQL).
  - `testContendedMultiItemBatchPreservesOrderAndLockSafetyInPostgres`: 9-item batch (>4 executor workers) mixing deposits, withdrawals, 1 `INSUFFICIENT_FUNDS` failure, and opposing transfers (`1150.00` and `1220.00` verified in PostgreSQL with exact index ordering `0..8`).

## 2. Preserved Evidence Files
- `maven-unit-test-output.txt` *(actual Maven console output from the latest `BatchTransactionServiceTest` run)*
- `com.newgen.banking.service.BatchTransactionServiceTest.txt`
- `TEST-com.newgen.banking.service.BatchTransactionServiceTest.xml`
- `com.newgen.banking.service.BatchTransactionServiceIntegrationTest.txt`
- `TEST-com.newgen.banking.service.BatchTransactionServiceIntegrationTest.xml`
- `test-record.md`

*(Note: Raw Maven console stdout for `BatchTransactionServiceIntegrationTest` was not redirected to a file during execution and is unavailable as a standalone log file; its verified Surefire `.txt` and `.xml` reports are preserved here.)*
