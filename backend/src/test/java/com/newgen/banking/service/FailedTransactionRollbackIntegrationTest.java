package com.newgen.banking.service;

import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.FailedTransaction;
import com.newgen.banking.model.TransactionAudit;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.repository.FailedTransactionRepository;
import com.newgen.banking.repository.TransactionAuditRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PostgreSQL integration tests verifying that failed_transaction records survive
 * primary TransactionService rollbacks via REQUIRES_NEW propagation.
 * Intentionally has NO class-level @Transactional.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class FailedTransactionRollbackIntegrationTest {

    @Autowired
    private IdempotentTransactionService idempotentTransactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private BankTransactionRepository bankTransactionRepository;

    @Autowired
    private TransactionAuditRepository transactionAuditRepository;

    @Autowired
    private FailedTransactionRepository failedTransactionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdAccountIds = new ArrayList<>();

    @AfterEach
    void cleanupTemporaryData() {
        if (createdAccountIds.isEmpty()) {
            return;
        }
        try {
            for (Long accountId : createdAccountIds) {
                jdbcTemplate.update(
                        "DELETE FROM failed_transaction WHERE source_account_id = ? OR target_account_id = ?",
                        accountId, accountId);
            }

            for (Long accountId : createdAccountIds) {
                List<TransactionAudit> audits = transactionAuditRepository.findByAccountId(accountId);
                if (!audits.isEmpty()) {
                    transactionAuditRepository.deleteAll(audits);
                }
            }

            Map<Long, BankTransaction> distinctTransactions = new LinkedHashMap<>();
            for (Long accountId : createdAccountIds) {
                List<BankTransaction> txs = bankTransactionRepository
                        .findByAccountId(accountId, Pageable.unpaged())
                        .getContent();
                for (BankTransaction tx : txs) {
                    distinctTransactions.put(tx.getId(), tx);
                }
            }
            if (!distinctTransactions.isEmpty()) {
                bankTransactionRepository.deleteAll(distinctTransactions.values());
            }

            for (Long accountId : createdAccountIds) {
                accountRepository.deleteById(accountId);
            }
        } finally {
            createdAccountIds.clear();
        }
    }

    @Test
    @DisplayName("1. Insufficient-funds withdrawal rolls back and commits one failed_transaction record")
    void testInsufficientFundsWithdrawalRollsBackAndSavesFailedRecord() {
        Account account = createTemporaryAccount(new BigDecimal("100.00"), "ACTIVE");
        Long accountId = account.getId();

        assertThatThrownBy(() -> idempotentTransactionService.withdraw(
                new WithdrawRequest(accountId, new BigDecimal("500.00"), "Overdraw attempt"), null))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(accountRepository.findById(accountId).orElseThrow().getBalance())
                .isEqualByComparingTo("100.00");
        assertThat(bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent()).isEmpty();
        assertThat(transactionAuditRepository.findByAccountId(accountId)).isEmpty();

        List<FailedTransaction> failures = findFailedTransactionsForAccount(accountId);
        assertThat(failures).hasSize(1);
        FailedTransaction failed = failures.get(0);
        assertThat(failed.getTransactionType()).isEqualTo("WITHDRAWAL");
        assertThat(failed.getAmount()).isEqualByComparingTo("500.00");
        assertThat(failed.getErrorCode()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(failed.getErrorMessage()).isEqualTo("Insufficient funds for transaction");
        assertThat(failed.getSourceAccount().getId()).isEqualTo(accountId);
        assertThat(failed.getTargetAccount()).isNull();
    }

    @Test
    @DisplayName("2. Frozen-account deposit rolls back and commits one failed_transaction record")
    void testFrozenAccountTransactionRollsBackAndSavesFailedRecord() {
        Account frozen = createTemporaryAccount(new BigDecimal("500.00"), "FROZEN");
        Long accountId = frozen.getId();

        assertThatThrownBy(() -> idempotentTransactionService.deposit(
                new DepositRequest(accountId, new BigDecimal("250.00"), "Deposit to frozen"), null))
                .isInstanceOf(ConflictException.class);

        assertThat(accountRepository.findById(accountId).orElseThrow().getBalance())
                .isEqualByComparingTo("500.00");
        assertThat(bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent()).isEmpty();

        List<FailedTransaction> failures = findFailedTransactionsForAccount(accountId);
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0).getTransactionType()).isEqualTo("DEPOSIT");
        assertThat(failures.get(0).getErrorCode()).isEqualTo("ACCOUNT_CONFLICT");
        assertThat(failures.get(0).getTargetAccount().getId()).isEqualTo(accountId);
    }

    @Test
    @DisplayName("3. Failed transfer leaves both account balances unchanged and saves a failed_transaction record")
    void testFailedTransferLeavesBalancesUnchangedAndSavesFailedRecord() {
        Account source = createTemporaryAccount(new BigDecimal("100.00"), "ACTIVE");
        Account target = createTemporaryAccount(new BigDecimal("500.00"), "ACTIVE");

        assertThatThrownBy(() -> idempotentTransactionService.transfer(
                new TransferRequest(source.getId(), target.getId(), new BigDecimal("300.00"), "Insufficient transfer"),
                null))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("100.00");
        assertThat(accountRepository.findById(target.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("500.00");
        assertThat(bankTransactionRepository.findByAccountId(source.getId(), Pageable.unpaged()).getContent()).isEmpty();

        List<FailedTransaction> failures = findFailedTransactionsForAccount(source.getId());
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0).getTransactionType()).isEqualTo("TRANSFER");
        assertThat(failures.get(0).getAmount()).isEqualByComparingTo("300.00");
        assertThat(failures.get(0).getErrorCode()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(failures.get(0).getSourceAccount().getId()).isEqualTo(source.getId());
        assertThat(failures.get(0).getTargetAccount().getId()).isEqualTo(target.getId());
    }

    @Test
    @DisplayName("4. Missing target account saves failed_transaction with NULL target FK without FK violation")
    void testMissingAccountDoesNotViolateForeignKey() {
        Account source = createTemporaryAccount(new BigDecimal("500.00"), "ACTIVE");
        long missingAccountId = 999_999_999L;

        assertThatThrownBy(() -> idempotentTransactionService.transfer(
                new TransferRequest(source.getId(), missingAccountId, new BigDecimal("100.00"), "Missing target"),
                null))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("500.00");

        List<FailedTransaction> failures = findFailedTransactionsForAccount(source.getId());
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0).getErrorCode()).isEqualTo("ACCOUNT_NOT_FOUND");
        assertThat(failures.get(0).getSourceAccount().getId()).isEqualTo(source.getId());
        assertThat(failures.get(0).getTargetAccount()).isNull();
    }

    @Test
    @DisplayName("5 & 6. Successful idempotent replay and payload mismatch conflict create no failed_transaction record")
    void testReplayAndPayloadMismatchCreateNoFailedRecord() {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"), "ACTIVE");
        Long accountId = account.getId();
        String key = "fail-audit-" + UUID.randomUUID();
        DepositRequest request = new DepositRequest(accountId, new BigDecimal("200.00"), "Initial deposit");

        IdempotentTransactionService.IdempotentOutcome first = idempotentTransactionService.deposit(request, key);
        IdempotentTransactionService.IdempotentOutcome replay = idempotentTransactionService.deposit(request, key);
        assertThat(first.replayed()).isFalse();
        assertThat(replay.replayed()).isTrue();

        assertThatThrownBy(() -> idempotentTransactionService.deposit(
                new DepositRequest(accountId, new BigDecimal("250.00"), "Mismatched deposit"), key))
                .isInstanceOf(ConflictException.class);

        assertThat(findFailedTransactionsForAccount(accountId)).isEmpty();
    }

    @Test
    @DisplayName("7. Duplicate-key race recovery does not create an incorrect failed_transaction record")
    void testDuplicateKeyRaceRecoveryCreatesNoFailedRecord() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"), "ACTIVE");
        Long accountId = account.getId();
        String sharedKey = "race-audit-" + UUID.randomUUID();
        DepositRequest request = new DepositRequest(accountId, new BigDecimal("300.00"), "Race deposit");

        int threadCount = 4;
        ExecutorService callers = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<IdempotentTransactionService.IdempotentOutcome>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threadCount; i++) {
                Callable<IdempotentTransactionService.IdempotentOutcome> task = () -> {
                    readyLatch.countDown();
                    if (!startLatch.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for start latch");
                    }
                    return idempotentTransactionService.deposit(request, sharedKey);
                };
                futures.add(callers.submit(task));
            }

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            for (Future<IdempotentTransactionService.IdempotentOutcome> future : futures) {
                try {
                    future.get(30, TimeUnit.SECONDS);
                } catch (ExecutionException ex) {
                    throw new AssertionError("Concurrent idempotent deposit failed unexpectedly", ex.getCause());
                }
            }
        } finally {
            startLatch.countDown();
            callers.shutdownNow();
            callers.awaitTermination(10, TimeUnit.SECONDS);
        }

        assertThat(accountRepository.findById(accountId).orElseThrow().getBalance())
                .isEqualByComparingTo("1300.00");
        assertThat(bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent()).hasSize(1);
        assertThat(findFailedTransactionsForAccount(accountId)).isEmpty();
    }

    private List<FailedTransaction> findFailedTransactionsForAccount(Long accountId) {
        return failedTransactionRepository.findAll().stream()
                .filter(f -> (f.getSourceAccount() != null && accountId.equals(f.getSourceAccount().getId()))
                        || (f.getTargetAccount() != null && accountId.equals(f.getTargetAccount().getId())))
                .toList();
    }

    private Account createTemporaryAccount(BigDecimal initialBalance, String status) {
        Customer customer = customerRepository.findAll().stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("At least one seeded customer must exist"));

        String accountNumber = "ACCT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 15).toUpperCase();
        Account account = new Account(customer, accountNumber, "CHECKING", initialBalance, "USD", status);
        Account saved = accountRepository.save(account);
        createdAccountIds.add(saved.getId());
        return saved;
    }
}
