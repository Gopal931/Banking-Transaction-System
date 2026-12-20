# Phase 5 – Step 5.4.2: Deposit and Withdrawal Rollback Integration Tests

## 1. Environment
- **Java:** 25 (`25.0.5.1`)
- **Spring Boot:** 3.4.5
- **Mockito / Byte Buddy:** Mockito 5.14.2 with Byte Buddy 1.17.5
- **Database:** PostgreSQL (`jdbc:postgresql://localhost:5432/banking_db`)
- **Test Class:** `backend/src/test/java/com/newgen/banking/service/DepositWithdrawalRollbackIntegrationTest.java`

## 2. Test Scenarios Implemented & Verified
1. **`testDepositRollbackWhenBankTransactionSaveFails`** (`0.057 s` — **PASS**)
   - Uses `@MockitoSpyBean` on `BankTransactionRepository`; stubs `save(...)` to throw `RuntimeException` after `accountRepository.save(...)` runs.
2. **`testDepositRollbackWhenTransactionAuditSaveFails`** (`0.094 s` — **PASS**)
   - Uses `@MockitoSpyBean` on `TransactionAuditRepository`; stubs `save(...)` to throw `RuntimeException` after `accountRepository.save(...)` and `bankTransactionRepository.save(...)` execute against PostgreSQL.
3. **`testWithdrawRollbackWhenBankTransactionSaveFails`** (`0.058 s` — **PASS**)
   - Uses `@MockitoSpyBean` on `BankTransactionRepository`; stubs `save(...)` to throw `RuntimeException` after `accountRepository.save(...)` deducts the withdrawal amount.
4. **`testWithdrawRollbackWhenTransactionAuditSaveFails`** (`0.836 s` — **PASS**)
   - Uses `@MockitoSpyBean` on `TransactionAuditRepository`; stubs `save(...)` to throw `RuntimeException` after `accountRepository.save(...)` and `bankTransactionRepository.save(...)` execute against PostgreSQL.

## 3. Rollback Assertions
Before invoking `transactionService.deposit(...)` / `withdraw(...)` directly (no `@Transactional` on the test method, no outer `TransactionTemplate`), `assertRollbackOnFailure(...)`:
- Captures `originalBalance` of account `1L`, `bankTransactionRepository.count()`, and `transactionAuditRepository.count()`.

After the `RuntimeException` propagates out of `TransactionService`:
- Reloads account `1L` from PostgreSQL and asserts its balance equals `originalBalance`.
- Asserts `bankTransactionRepository.count()` and `transactionAuditRepository.count()` remain unchanged.
- `@AfterEach` resets Mockito spies (`Mockito.reset(bankTransactionRepository, transactionAuditRepository)`).

## 4. Verified Execution Results
- **Date / Time:** `2026-11-28T17:49:31+05:30`
- **Command:** `.\mvnw.cmd clean test -Dtest=DepositWithdrawalRollbackIntegrationTest` (from `backend/`)
- **Tests run:** `4`
- **Failures:** `0`
- **Errors:** `0`
- **Skipped:** `0`
- **Build Result:** **`BUILD SUCCESS`**

## 5. Evidence Files
- `maven-test-output.txt`
- `com.newgen.banking.service.DepositWithdrawalRollbackIntegrationTest.txt`
- `TEST-com.newgen.banking.service.DepositWithdrawalRollbackIntegrationTest.xml`
