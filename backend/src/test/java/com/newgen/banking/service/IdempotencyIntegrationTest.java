package com.newgen.banking.service;

import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.TransactionAudit;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import com.newgen.banking.repository.CustomerRepository;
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
 * PostgreSQL integration tests for idempotent deposit, withdrawal, and transfer processing,
 * including payload-mismatch 409 conflicts, invalid key rejection, rollback preservation,
 * and concurrent duplicate Idempotency-Key handling backed by uq_transaction_idempotency_key.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class IdempotencyIntegrationTest {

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
    @DisplayName("1-2. First deposit and repeated identical deposit with Idempotency-Key credit only once")
    void testIdempotentDepositFirstAndReplay() {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        String key = "dep-" + UUID.randomUUID();
        DepositRequest request = new DepositRequest(account.getId(), new BigDecimal("250.00"), "Payroll");

        IdempotentTransactionService.IdempotentOutcome first = idempotentTransactionService.deposit(request, key);
        assertThat(first.replayed()).isFalse();
        assertThat(first.response().getTransactionReference()).startsWith("TXN-");

        IdempotentTransactionService.IdempotentOutcome replay = idempotentTransactionService.deposit(
                new DepositRequest(account.getId(), new BigDecimal("250.0"), "Payroll"), key);
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.response().getId()).isEqualTo(first.response().getId());
        assertThat(replay.response().getTransactionReference()).isEqualTo(first.response().getTransactionReference());

        assertThat(accountRepository.findById(account.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("1250.00");
        assertThat(bankTransactionRepository.findByAccountId(account.getId(), Pageable.unpaged()).getContent())
                .hasSize(1);
    }

    @Test
    @DisplayName("3-4. First withdrawal and repeated identical withdrawal with Idempotency-Key deduct only once")
    void testIdempotentWithdrawalFirstAndReplay() {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        String key = "wd-" + UUID.randomUUID();
        WithdrawRequest request = new WithdrawRequest(account.getId(), new BigDecimal("300.00"), "ATM");

        IdempotentTransactionService.IdempotentOutcome first = idempotentTransactionService.withdraw(request, key);
        assertThat(first.replayed()).isFalse();

        IdempotentTransactionService.IdempotentOutcome replay = idempotentTransactionService.withdraw(request, key);
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.response().getId()).isEqualTo(first.response().getId());

        assertThat(accountRepository.findById(account.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("700.00");
        assertThat(bankTransactionRepository.findByAccountId(account.getId(), Pageable.unpaged()).getContent())
                .hasSize(1);
    }

    @Test
    @DisplayName("5-6. First transfer and repeated identical transfer with Idempotency-Key transfer only once")
    void testIdempotentTransferFirstAndReplay() {
        Account source = createTemporaryAccount(new BigDecimal("1000.00"));
        Account target = createTemporaryAccount(new BigDecimal("500.00"));
        String key = "trf-" + UUID.randomUUID();
        TransferRequest request = new TransferRequest(source.getId(), target.getId(), new BigDecimal("200.00"), "Rent");

        IdempotentTransactionService.IdempotentOutcome first = idempotentTransactionService.transfer(request, key);
        assertThat(first.replayed()).isFalse();

        IdempotentTransactionService.IdempotentOutcome replay = idempotentTransactionService.transfer(request, key);
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.response().getId()).isEqualTo(first.response().getId());

        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("800.00");
        assertThat(accountRepository.findById(target.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("700.00");
        assertThat(bankTransactionRepository.findByAccountId(source.getId(), Pageable.unpaged()).getContent())
                .hasSize(1);
    }

    @Test
    @DisplayName("7-8. Same Idempotency-Key with different amount or different account throws ConflictException (409)")
    void testSameKeyWithDifferentAmountOrAccountThrowsConflict() {
        Account accountA = createTemporaryAccount(new BigDecimal("1000.00"));
        Account accountB = createTemporaryAccount(new BigDecimal("1000.00"));
        String key = "conflict-" + UUID.randomUUID();

        idempotentTransactionService.deposit(
                new DepositRequest(accountA.getId(), new BigDecimal("100.00"), "Initial"), key);

        assertThatThrownBy(() -> idempotentTransactionService.deposit(
                new DepositRequest(accountA.getId(), new BigDecimal("150.00"), "Initial"), key))
                .isInstanceOf(ConflictException.class);

        assertThatThrownBy(() -> idempotentTransactionService.deposit(
                new DepositRequest(accountB.getId(), new BigDecimal("100.00"), "Initial"), key))
                .isInstanceOf(ConflictException.class);

        assertThat(accountRepository.findById(accountA.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("1100.00");
        assertThat(accountRepository.findById(accountB.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("1000.00");
    }

    @Test
    @DisplayName("9-10-12. Requests without key, invalid keys, and distinct keys behave properly")
    void testNoKeyInvalidKeysAndDistinctKeys() {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));

        // Requests without key process normally twice
        IdempotentTransactionService.IdempotentOutcome noKey1 = idempotentTransactionService.deposit(
                new DepositRequest(account.getId(), new BigDecimal("50.00"), "No key 1"), null);
        IdempotentTransactionService.IdempotentOutcome noKey2 = idempotentTransactionService.deposit(
                new DepositRequest(account.getId(), new BigDecimal("50.00"), "No key 2"), null);
        assertThat(noKey1.response().getId()).isNotEqualTo(noKey2.response().getId());

        // Blank and >128 char keys are rejected
        assertThatThrownBy(() -> idempotentTransactionService.deposit(
                new DepositRequest(account.getId(), new BigDecimal("10.00"), "Blank"), "   "))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> idempotentTransactionService.deposit(
                new DepositRequest(account.getId(), new BigDecimal("10.00"), "Too long"), "x".repeat(129)))
                .isInstanceOf(InvalidRequestException.class);

        // Distinct keys process independent transactions
        IdempotentTransactionService.IdempotentOutcome k1 = idempotentTransactionService.deposit(
                new DepositRequest(account.getId(), new BigDecimal("25.00"), "Key 1"), "k1-" + UUID.randomUUID());
        IdempotentTransactionService.IdempotentOutcome k2 = idempotentTransactionService.deposit(
                new DepositRequest(account.getId(), new BigDecimal("25.00"), "Key 2"), "k2-" + UUID.randomUUID());
        assertThat(k1.response().getId()).isNotEqualTo(k2.response().getId());

        assertThat(accountRepository.findById(account.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("1150.00");
    }

    @Test
    @DisplayName("11. Concurrent duplicate requests with the same Idempotency-Key execute only one financial operation")
    void testConcurrentDuplicateIdempotencyKeyExecutesOnce() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        String sharedKey = "conc-" + UUID.randomUUID();
        DepositRequest request = new DepositRequest(account.getId(), new BigDecimal("400.00"), "Concurrent deposit");

        int threadCount = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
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
                futures.add(executor.submit(task));
            }

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            List<IdempotentTransactionService.IdempotentOutcome> outcomes = new ArrayList<>();
            for (Future<IdempotentTransactionService.IdempotentOutcome> future : futures) {
                try {
                    outcomes.add(future.get(30, TimeUnit.SECONDS));
                } catch (ExecutionException ex) {
                    throw new AssertionError("Concurrent idempotent request failed unexpectedly", ex.getCause());
                }
            }

            assertThat(outcomes).hasSize(threadCount);
            Long firstTxId = outcomes.get(0).response().getId();
            assertThat(outcomes).allSatisfy(o -> assertThat(o.response().getId()).isEqualTo(firstTxId));
            assertThat(outcomes.stream().filter(o -> !o.replayed()).count()).isEqualTo(1L);

            assertThat(accountRepository.findById(account.getId()).orElseThrow().getBalance())
                    .isEqualByComparingTo("1400.00");
            assertThat(bankTransactionRepository.findByAccountId(account.getId(), Pageable.unpaged()).getContent())
                    .hasSize(1);
        } finally {
            startLatch.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("13. Failed transaction with Idempotency-Key rolls back balance and does not reserve the key")
    void testFailedTransactionRollsBackAndDoesNotReserveKey() {
        Account account = createTemporaryAccount(new BigDecimal("100.00"));
        String key = "fail-" + UUID.randomUUID();

        assertThatThrownBy(() -> idempotentTransactionService.withdraw(
                new WithdrawRequest(account.getId(), new BigDecimal("500.00"), "Overdraw"), key))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(accountRepository.findById(account.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("100.00");
        assertThat(bankTransactionRepository.findByIdempotencyKey(key)).isEmpty();
    }

    private Account createTemporaryAccount(BigDecimal initialBalance) {
        Customer customer = customerRepository.findAll().stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("At least one seeded customer must exist"));

        String accountNumber = "ACCT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 15).toUpperCase();
        Account account = new Account(customer, accountNumber, "CHECKING", initialBalance, "USD", "ACTIVE");
        Account saved = accountRepository.save(account);
        createdAccountIds.add(saved.getId());
        return saved;
    }
}
