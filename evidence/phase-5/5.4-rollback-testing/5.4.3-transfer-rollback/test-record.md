# Phase 5 – Step 5.4.3: Transfer Rollback Integration Tests

## 1. Environment
- **Java:** 25 (`25.0.5.1`)
- **Spring Boot:** 3.4.5
- **Mockito / Byte Buddy:** Mockito 5.14.2 with Byte Buddy 1.17.5
- **Database:** PostgreSQL (`jdbc:postgresql://localhost:5432/banking_db`)
- **Test Class:** `backend/src/test/java/com/newgen/banking/service/TransferRollbackIntegrationTest.java`

## 2. Test Scenarios Implemented & Verified
1. **`testTransferRollbackWhenBankTransactionSaveFails`** (`0.457 s` — **PASS**)
   - Uses `@MockitoSpyBean` on `BankTransactionRepository`.
   - Stubs `bankTransactionRepository.save(any(BankTransaction.class))` to throw `RuntimeException("Simulated bank_transaction save failure")`.
   - Invokes `transactionService.transfer(...)` directly (no `@Transactional` on the test method, no outer `TransactionTemplate`) between existing `ACTIVE` accounts `1L` and `2L`.
2. **`testTransferRollbackWhenTransactionAuditSaveFails`** (`0.117 s` — **PASS**)
   - Uses `@MockitoSpyBean` on `TransactionAuditRepository`.
   - Stubs `transactionAuditRepository.save(any(TransactionAudit.class))` to throw `RuntimeException("Simulated first transaction_audit save failure")` on the first audit save.
   - Invokes `transactionService.transfer(...)` directly after real `accountRepository.save(...)` and `bankTransactionRepository.save(...)` calls execute against PostgreSQL.

## 3. Rollback Assertions
Before invoking `transactionService.transfer(...)`, `assertTransferRollbackOnFailure(...)`:
- Verifies both accounts (`1L`, `2L`) are `ACTIVE`, share matching currency, and source balance `>= 100.00`.
- Captures `sourceOriginalBalance`, `targetOriginalBalance`, `bankTransactionRepository.count()`, and `transactionAuditRepository.count()`.

After the `RuntimeException` propagates out of `TransactionService.transfer(...)`:
- Reloads both accounts from PostgreSQL and asserts both balances equal their original values.
- Asserts `bankTransactionRepository.count()` and `transactionAuditRepository.count()` remain unchanged.
- `@AfterEach` resets Mockito spies (`Mockito.reset(bankTransactionRepository, transactionAuditRepository)`).

## 4. Verified Execution Results
- **Date / Time:** `2026-11-29T10:45:24+05:30`
- **Command:** `.\mvnw.cmd clean test -Dtest=TransferRollbackIntegrationTest` (from `backend/`)
- **Tests run:** `2`
- **Failures:** `0`
- **Errors:** `0`
- **Skipped:** `0`
- **Time elapsed:** `15.27 s` (total Maven build `25.223 s`)
- **Build Result:** **`BUILD SUCCESS`**

## 5. Evidence Files
- **Latest passing run:**
  - `maven-test-output-final.txt`
  - `com.newgen.banking.service.TransferRollbackIntegrationTest.txt`
  - `TEST-com.newgen.banking.service.TransferRollbackIntegrationTest.xml`
- **Historical traces (preserved):**
  - `maven-test-output.txt` (earlier DB connection failure run)
  - `com.newgen.banking.service.TransferRollbackIntegrationTest.skipped-backup.txt` (initial skipped run)
  - `TEST-com.newgen.banking.service.TransferRollbackIntegrationTest.skipped-backup.xml` (initial skipped run)
