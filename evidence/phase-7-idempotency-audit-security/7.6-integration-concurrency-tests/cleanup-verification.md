# Step 7.6 – Test Database Cleanup Verification

## Cleanup Fix Summary

Both integration test classes below now clean up associated `failed_transaction` records created during failure/rollback test cases before deleting temporary accounts:

1. `backend/src/test/java/com/newgen/banking/service/ConcurrentTransactionProcessorIntegrationTest.java` (`@AfterEach cleanupTemporaryData()`)
2. `backend/src/test/java/com/newgen/banking/service/IdempotencyIntegrationTest.java` (`@AfterEach cleanupTemporaryData()`)

## Cleanup Execution Order

For each `accountId` in `createdAccountIds` (inside `try { ... } finally { createdAccountIds.clear(); }`):

1. `failed_transaction` — parameterized `JdbcTemplate`:
   `DELETE FROM failed_transaction WHERE source_account_id = ? OR target_account_id = ?`
2. `transaction_audit` — deleted via `TransactionAuditRepository`
3. `bank_transaction` — distinct transactions deleted via `BankTransactionRepository`
4. `account` — temporary accounts deleted via `AccountRepository.deleteById(accountId)`

## Safety Guarantees

- Uses parameterized JDBC statements (`?` placeholders) rather than SQL string concatenation.
- Scoped strictly to `createdAccountIds`; never deletes unrelated rows or globally deletes `NULL` account references.
- Prevents `fk_failed_tx_source_account` / `fk_failed_tx_target_account` (`ON DELETE SET NULL`) from leaving orphaned `failed_transaction` rows behind after temporary account deletion.
