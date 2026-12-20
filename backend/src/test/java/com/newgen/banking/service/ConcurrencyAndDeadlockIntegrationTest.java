package com.newgen.banking.service;

import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.InsufficientFundsException;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.TestPropertySource;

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
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Multithreaded PostgreSQL concurrency and deadlock-prevention integration tests.
 * Uses isolated temporary accounts (never modifying seeded accounts) and executes each
 * worker directly through TransactionService without test-level @Transactional.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.format_sql=false"
})
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class ConcurrencyAndDeadlockIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(ConcurrencyAndDeadlockIntegrationTest.class);
    private static final long LATCH_TIMEOUT_SECONDS = 10;
    private static final long FUTURE_TIMEOUT_SECONDS = 30;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private BankTransactionRepository bankTransactionRepository;

    @Autowired
    private TransactionAuditRepository transactionAuditRepository;

    private final List<Long> createdAccountIds = new ArrayList<>();
    private volatile boolean activeWorkersRemaining = false;

    @AfterEach
    void cleanupTemporaryData() {
        if (activeWorkersRemaining) {
            createdAccountIds.clear();
            activeWorkersRemaining = false;
            throw new IllegalStateException(
                    "Skipping temporary account cleanup because worker threads did not terminate safely");
        }
        if (createdAccountIds.isEmpty()) {
            return;
        }
        try {
            // 1. Delete TransactionAudit rows first (fk_audit_account ON DELETE RESTRICT)
            for (Long accountId : createdAccountIds) {
                List<TransactionAudit> audits = transactionAuditRepository.findByAccountId(accountId);
                if (!audits.isEmpty()) {
                    transactionAuditRepository.deleteAll(audits);
                }
            }

            // 2. Delete distinct BankTransaction rows (fk_transaction_source/target_account ON DELETE RESTRICT)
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

            // 3. Delete temporary Account rows
            for (Long accountId : createdAccountIds) {
                accountRepository.deleteById(accountId);
            }
        } finally {
            createdAccountIds.clear();
        }
    }

    @Test
    @DisplayName("Concurrent withdrawals (7000 and 5000 on 10000 balance): only one succeeds and balance stays non-negative")
    void testConcurrentWithdrawalsPreventNegativeBalance() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("10000.00"));
        Long accountId = account.getId();
        log.info("Concurrent withdrawal test started accountId={} openingBalance=10000.00", accountId);

        List<Callable<TransactionResponse>> tasks = List.of(
                () -> executeLoggedWithdraw(accountId, new BigDecimal("7000.00")),
                () -> executeLoggedWithdraw(accountId, new BigDecimal("5000.00"))
        );

        List<TaskOutcome<TransactionResponse>> outcomes = runConcurrently(tasks);

        List<TransactionResponse> successes = outcomes.stream()
                .filter(TaskOutcome::isSuccess)
                .map(TaskOutcome::value)
                .toList();
        List<Throwable> failures = outcomes.stream()
                .filter(o -> !o.isSuccess())
                .map(TaskOutcome::error)
                .toList();

        assertThat(successes).hasSize(1);
        assertThat(successes.get(0).getStatus()).isEqualTo("SUCCESS");
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).isInstanceOf(InsufficientFundsException.class);

        Account reloaded = accountRepository.findById(accountId).orElseThrow();
        BigDecimal expectedRemaining = new BigDecimal("10000.00").subtract(successes.get(0).getAmount());
        assertThat(reloaded.getBalance()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
        assertThat(reloaded.getBalance()).isEqualByComparingTo(expectedRemaining);
        assertThat(reloaded.getBalance()).satisfiesAnyOf(
                b -> assertThat(b).isEqualByComparingTo("3000.00"),
                b -> assertThat(b).isEqualByComparingTo("5000.00")
        );

        List<BankTransaction> txs = bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent();
        assertThat(txs).hasSize(1);
        assertThat(txs.get(0).getTransactionType()).isEqualTo("WITHDRAWAL");

        List<TransactionAudit> audits = transactionAuditRepository.findByAccountId(accountId);
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).getActionType()).isEqualTo("DEBIT");

        log.info("Concurrent withdrawal test verified accountId={} succeededAmount={} finalBalance={}",
                accountId, successes.get(0).getAmount(), reloaded.getBalance());

        System.out.println();
        System.out.println("=== Concurrent Withdrawal Test Summary (10,000 -> 7,000 vs 5,000) ===");
        System.out.printf("Account ID: %d | Opening Balance: 10000.00%n", accountId);
        System.out.printf("PASSED -> Withdraw %s | txRef=%s | New Balance=%s%n",
                successes.get(0).getAmount(),
                successes.get(0).getTransactionReference(),
                reloaded.getBalance());
        System.out.printf("FAILED -> %s%n", failures.get(0).getMessage());
        System.out.printf("Final Verified Balance: %s%n", reloaded.getBalance());
        System.out.println("====================================================================");
    }

    private TransactionResponse executeLoggedWithdraw(Long accountId, BigDecimal amount) {
        String threadName = Thread.currentThread().getName();
        try {
            TransactionResponse response = transactionService.withdraw(
                    new WithdrawRequest(accountId, amount, "Concurrent withdrawal " + amount));
            log.info("Thread [{}] withdraw amount={} -> SUCCESS txRef={} updatedBalance={}",
                    threadName, amount, response.getTransactionReference(), response.getUpdatedBalance());
            return response;
        } catch (RuntimeException ex) {
            log.warn("Thread [{}] withdraw amount={} -> FAILED reason={}",
                    threadName, amount, ex.getMessage());
            throw ex;
        }
    }

    @Test
    @DisplayName("Concurrent deposits (6 x 250.00): all succeed with zero lost updates")
    void testConcurrentDepositsHaveNoLostUpdates() throws Exception {
        BigDecimal initialBalance = new BigDecimal("1000.00");
        BigDecimal depositAmount = new BigDecimal("250.00");
        int depositCount = 6;

        Account account = createTemporaryAccount(initialBalance);
        Long accountId = account.getId();

        List<Callable<TransactionResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < depositCount; i++) {
            final int index = i + 1;
            tasks.add(() -> transactionService.deposit(
                    new DepositRequest(accountId, depositAmount, "Concurrent deposit #" + index)));
        }

        List<TaskOutcome<TransactionResponse>> outcomes = runConcurrently(tasks);

        assertThat(outcomes).hasSize(depositCount);
        assertThat(outcomes).allSatisfy(outcome -> {
            assertThat(outcome.isSuccess()).isTrue();
            assertThat(outcome.value().getStatus()).isEqualTo("SUCCESS");
        });

        BigDecimal expectedBalance = initialBalance.add(depositAmount.multiply(BigDecimal.valueOf(depositCount)));
        Account reloaded = accountRepository.findById(accountId).orElseThrow();
        assertThat(reloaded.getBalance()).isEqualByComparingTo(expectedBalance);

        List<BankTransaction> txs = bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent();
        assertThat(txs).hasSize(depositCount);
        assertThat(txs).allMatch(tx -> "DEPOSIT".equals(tx.getTransactionType()));

        List<TransactionAudit> audits = transactionAuditRepository.findByAccountId(accountId);
        assertThat(audits).hasSize(depositCount);
        assertThat(audits).allMatch(a -> "CREDIT".equals(a.getActionType()));
    }

    @Test
    @DisplayName("Concurrent bidirectional transfers (3 A->B of 200, 3 B->A of 150): no deadlocks and total balance conserved")
    void testConcurrentBidirectionalTransfersPreventDeadlocksAndConserveBalance() throws Exception {
        BigDecimal initialA = new BigDecimal("5000.00");
        BigDecimal initialB = new BigDecimal("5000.00");
        BigDecimal amountAtoB = new BigDecimal("200.00");
        BigDecimal amountBtoA = new BigDecimal("150.00");
        int transfersPerDirection = 3;

        Account accountA = createTemporaryAccount(initialA);
        Account accountB = createTemporaryAccount(initialB);
        Long idA = accountA.getId();
        Long idB = accountB.getId();

        List<Callable<TransactionResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < transfersPerDirection; i++) {
            final int index = i + 1;
            tasks.add(() -> transactionService.transfer(
                    new TransferRequest(idA, idB, amountAtoB, "Bidirectional A->B #" + index)));
            tasks.add(() -> transactionService.transfer(
                    new TransferRequest(idB, idA, amountBtoA, "Bidirectional B->A #" + index)));
        }

        List<TaskOutcome<TransactionResponse>> outcomes = runConcurrently(tasks);

        assertThat(outcomes).hasSize(transfersPerDirection * 2);
        assertThat(outcomes).allSatisfy(outcome -> {
            assertThat(outcome.isSuccess()).isTrue();
            assertThat(outcome.value().getStatus()).isEqualTo("SUCCESS");
        });

        BigDecimal totalAtoB = amountAtoB.multiply(BigDecimal.valueOf(transfersPerDirection));
        BigDecimal totalBtoA = amountBtoA.multiply(BigDecimal.valueOf(transfersPerDirection));
        BigDecimal expectedA = initialA.subtract(totalAtoB).add(totalBtoA);
        BigDecimal expectedB = initialB.add(totalAtoB).subtract(totalBtoA);

        Account reloadedA = accountRepository.findById(idA).orElseThrow();
        Account reloadedB = accountRepository.findById(idB).orElseThrow();

        assertThat(reloadedA.getBalance()).isEqualByComparingTo(expectedA);
        assertThat(reloadedB.getBalance()).isEqualByComparingTo(expectedB);
        assertThat(reloadedA.getBalance().add(reloadedB.getBalance()))
                .isEqualByComparingTo(initialA.add(initialB));

        List<BankTransaction> txsA = bankTransactionRepository.findByAccountId(idA, Pageable.unpaged()).getContent();
        List<BankTransaction> txsB = bankTransactionRepository.findByAccountId(idB, Pageable.unpaged()).getContent();
        assertThat(txsA).hasSize(transfersPerDirection * 2);
        assertThat(txsB).hasSize(transfersPerDirection * 2);

        List<TransactionAudit> auditsA = transactionAuditRepository.findByAccountId(idA);
        List<TransactionAudit> auditsB = transactionAuditRepository.findByAccountId(idB);
        assertThat(auditsA).hasSize(transfersPerDirection * 2);
        assertThat(auditsB).hasSize(transfersPerDirection * 2);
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

    private <T> List<TaskOutcome<T>> runConcurrently(List<Callable<T>> tasks) throws InterruptedException {
        int threadCount = tasks.size();
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>(threadCount);
        activeWorkersRemaining = false;

        try {
            for (Callable<T> task : tasks) {
                futures.add(executor.submit(() -> {
                    readyLatch.countDown();
                    if (!startLatch.await(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent start signal");
                    }
                    return task.call();
                }));
            }

            if (!readyLatch.await(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for worker threads to become ready");
            }
            startLatch.countDown();

            List<TaskOutcome<T>> outcomes = new ArrayList<>(threadCount);
            for (Future<T> future : futures) {
                try {
                    outcomes.add(TaskOutcome.success(future.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS)));
                } catch (InterruptedException ie) {
                    for (Future<T> pending : futures) {
                        if (!pending.isDone()) {
                            pending.cancel(true);
                        }
                    }
                    Thread.currentThread().interrupt();
                    throw ie;
                } catch (ExecutionException ex) {
                    outcomes.add(TaskOutcome.failure(ex.getCause()));
                } catch (TimeoutException ex) {
                    for (Future<T> pending : futures) {
                        if (!pending.isDone()) {
                            pending.cancel(true);
                        }
                    }
                    throw new AssertionError(
                            "Concurrent task timed out after " + FUTURE_TIMEOUT_SECONDS + " seconds", ex);
                }
            }
            return outcomes;
        } finally {
            startLatch.countDown();
            for (Future<T> future : futures) {
                if (!future.isDone()) {
                    future.cancel(true);
                }
            }
            executor.shutdown();
            boolean wasInterrupted = Thread.interrupted();
            boolean terminated = false;
            try {
                if (executor.awaitTermination(15, TimeUnit.SECONDS)) {
                    terminated = true;
                } else {
                    executor.shutdownNow();
                    terminated = executor.awaitTermination(5, TimeUnit.SECONDS);
                }
            } catch (InterruptedException ie) {
                executor.shutdownNow();
                wasInterrupted = true;
            } finally {
                if (wasInterrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            if (!terminated) {
                activeWorkersRemaining = true;
                throw new IllegalStateException(
                        "ExecutorService did not terminate safely; preserving temporary test data");
            }
        }
    }

    private record TaskOutcome<T>(T value, Throwable error) {
        static <T> TaskOutcome<T> success(T value) {
            return new TaskOutcome<>(value, null);
        }

        static <T> TaskOutcome<T> failure(Throwable error) {
            return new TaskOutcome<>(null, error);
        }

        boolean isSuccess() {
            return error == null;
        }
    }
}
