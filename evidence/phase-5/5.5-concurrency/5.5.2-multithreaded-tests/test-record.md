# Phase 5.5.2 – Multithreaded PostgreSQL Concurrency Integration Tests

## 1. Test Information

- **Project:** Banking Transaction Processing System
- **Phase:** 5.5 – Deadlock Prevention & Concurrency Verification
- **Step:** 5.5.2
- **Test Class:** `backend/src/test/java/com/newgen/banking/service/ConcurrencyAndDeadlockIntegrationTest.java`
- **Execution Timestamp:** `2026-12-07T14:26:09+05:30`
- **Database:** PostgreSQL (`jdbc:postgresql://localhost:5432/banking_db`)
- **Test Framework:** JUnit 5 (`5.11.4`), Spring Boot Test (`3.4.5`)
- **Concurrency Mechanisms:** `ExecutorService`, `CountDownLatch`, `Future`

## 2. Test Scenarios

### Test 1: `testConcurrentWithdrawalsPreventNegativeBalance`
- Initial balance: `10,000.00`
- Concurrent withdrawals: `7,000.00` and `5,000.00`
- Expected: Exactly one withdrawal succeeds (`SUCCESS`) and the other fails with `InsufficientFundsException`.
- Verification: Final balance remains non-negative (`3,000.00` or `5,000.00`), 1 `WITHDRAWAL` `BankTransaction`, and 1 `DEBIT` `TransactionAudit`.
- **Result:** **PASS**

### Test 2: `testConcurrentDepositsHaveNoLostUpdates`
- Initial balance: `1,000.00`
- Concurrent deposits: `6` × `250.00`
- Expected final balance: `2,500.00`
- Verification: All 6 deposits succeed without lost updates, 6 `DEPOSIT` `BankTransaction` records, and 6 `CREDIT` `TransactionAudit` records.
- **Result:** **PASS**

### Test 3: `testConcurrentBidirectionalTransfersPreventDeadlocksAndConserveBalance`
- Initial Account A balance: `5,000.00`; Initial Account B balance: `5,000.00`
- Concurrent transfers: `3` × `A -> B` (`200.00`) and `3` × `B -> A` (`150.00`)
- Expected Account A balance: `4,850.00`; Expected Account B balance: `5,150.00`; Combined balance: `10,000.00`
- Verification: All 6 transfers complete without deadlocks or timeouts, and total balance is conserved.
- **Result:** **PASS**

## 3. Maven Execution Results

| Metric | Result |
|---|---:|
| Tests executed | 3 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Test execution time | 14.93 seconds |
| Total Maven time | 19.941 seconds |
| Build status | `BUILD SUCCESS` |

## 4. Verified Thread-Level Execution Log (`2026-12-07`)

```json
{"@timestamp":"2026-12-07T14:26:09.0678825+05:30","message":"Concurrent withdrawal test started accountId=1924 openingBalance=10000.00","thread_name":"main","level":"INFO"}
{"@timestamp":"2026-12-07T14:26:09.0827441+05:30","message":"Thread [pool-4-thread-2] withdraw amount=5000.00 -> SUCCESS txRef=TXN-20261207-3db62eac-1c14-4a01-8a87-36c5427d92d1 updatedBalance=5000.00","thread_name":"pool-4-thread-2","level":"INFO"}
{"@timestamp":"2026-12-07T14:26:09.0867287+05:30","message":"Thread [pool-4-thread-1] withdraw amount=7000.00 -> FAILED reason=Insufficient funds in account ACCT-6D2D7659132E4BE (available: 5000.00, requested: 7000.00)","thread_name":"pool-4-thread-1","level":"WARN"}
{"@timestamp":"2026-12-07T14:26:09.1090734+05:30","message":"Concurrent withdrawal test verified accountId=1924 succeededAmount=5000.00 finalBalance=5000.00","thread_name":"main","level":"INFO"}
```

## 5. Technical Verification

- Executed against live PostgreSQL (`banking_db`) without test-level `@Transactional` or `TransactionTemplate`.
- Workers invoked the Spring-managed `TransactionService` in independent database transactions.
- Pessimistic row-level locking (`findByIdForUpdate`) and ascending transfer lock ordering prevented lost updates, negative balances, and deadlocks.
- Isolated temporary accounts and their `transaction_audit` and `bank_transaction` records were cleaned up in `@AfterEach`, preserving all seeded data.

## 6. Console & Surefire Evidence (`2026-12-07T14:31:54+05:30`)

```text
=== Concurrent Withdrawal Test Summary (10,000 -> 7,000 vs 5,000) ===
Account ID: 1928 | Opening Balance: 10000.00
PASSED -> Withdraw 5000.00 | txRef=TXN-20261207-c8e78456-6cfb-46be-a464-1c6b2097df60 | New Balance=5000.00
FAILED -> Insufficient funds in account ACCT-4931531965E64FA (available: 5000.00, requested: 7000.00)
Final Verified Balance: 5000.00
====================================================================
```

- `surefire-console-output.txt`
- `com.newgen.banking.service.ConcurrencyAndDeadlockIntegrationTest.txt`
- `TEST-com.newgen.banking.service.ConcurrencyAndDeadlockIntegrationTest.xml`
