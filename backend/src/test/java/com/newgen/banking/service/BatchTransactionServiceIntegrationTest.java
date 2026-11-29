package com.newgen.banking.service;

import com.newgen.banking.dto.BatchItemStatus;
import com.newgen.banking.dto.BatchTransactionItemRequest;
import com.newgen.banking.dto.BatchTransactionRequest;
import com.newgen.banking.dto.BatchTransactionResponse;
import com.newgen.banking.dto.BatchTransactionType;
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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PostgreSQL integration tests for BatchTransactionService using the real
 * Spring-managed TransactionService, repositories, and transactionExecutor bean.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class BatchTransactionServiceIntegrationTest {

    @Autowired
    private BatchTransactionService batchTransactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private BankTransactionRepository bankTransactionRepository;

    @Autowired
    private TransactionAuditRepository transactionAuditRepository;

    private final List<Long> createdAccountIds = new ArrayList<>();

    @AfterEach
    void cleanupTemporaryData() {
        if (createdAccountIds.isEmpty()) {
            return;
        }
        try {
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
    @DisplayName("processBatch executes valid mixed transactions against PostgreSQL and updates balances")
    void testProcessBatchExecutesValidMixedTransactionsInPostgres() {
        Account accountA = createTemporaryAccount(new BigDecimal("1000.00"));
        Account accountB = createTemporaryAccount(new BigDecimal("500.00"));

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, accountA.getId(), null,
                        new BigDecimal("250.00"), "Batch deposit A"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, accountB.getId(), null,
                        new BigDecimal("100.00"), "Batch withdrawal B"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, accountA.getId(), accountB.getId(),
                        new BigDecimal("200.00"), "Batch transfer A->B")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatch(request);

        assertThat(response.getTotalItems()).isEqualTo(3);
        assertThat(response.getSuccessCount()).isEqualTo(3);
        assertThat(response.getFailedCount()).isZero();
        assertThat(response.getResults()).hasSize(3);

        for (int i = 0; i < 3; i++) {
            assertThat(response.getResults().get(i).getItemIndex()).isEqualTo(i);
            assertThat(response.getResults().get(i).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);
            assertThat(response.getResults().get(i).getTransactionReference()).isNotBlank();
        }

        Account reloadedA = accountRepository.findById(accountA.getId()).orElseThrow();
        Account reloadedB = accountRepository.findById(accountB.getId()).orElseThrow();
        assertThat(reloadedA.getBalance()).isEqualByComparingTo("1050.00");
        assertThat(reloadedB.getBalance()).isEqualByComparingTo("600.00");
    }

    @Test
    @DisplayName("processBatch isolates failed item and preserves order for remaining PostgreSQL items")
    void testProcessBatchIsolatesFailureAndPreservesOrderInPostgres() {
        Account accountA = createTemporaryAccount(new BigDecimal("100.00"));
        Account accountB = createTemporaryAccount(new BigDecimal("500.00"));

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, accountA.getId(), null,
                        new BigDecimal("50.00"), "Valid deposit A"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, accountA.getId(), null,
                        new BigDecimal("5000.00"), "Overdraw withdrawal A"),
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, accountB.getId(), null,
                        new BigDecimal("100.00"), "Valid deposit B")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatch(request);

        assertThat(response.getTotalItems()).isEqualTo(3);
        assertThat(response.getSuccessCount()).isEqualTo(2);
        assertThat(response.getFailedCount()).isEqualTo(1);
        assertThat(response.getResults()).hasSize(3);

        assertThat(response.getResults().get(0).getItemIndex()).isZero();
        assertThat(response.getResults().get(0).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);

        assertThat(response.getResults().get(1).getItemIndex()).isEqualTo(1);
        assertThat(response.getResults().get(1).getStatus()).isEqualTo(BatchItemStatus.FAILED);
        assertThat(response.getResults().get(1).getErrorCode()).isEqualTo("INSUFFICIENT_FUNDS");

        assertThat(response.getResults().get(2).getItemIndex()).isEqualTo(2);
        assertThat(response.getResults().get(2).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);

        Account reloadedA = accountRepository.findById(accountA.getId()).orElseThrow();
        Account reloadedB = accountRepository.findById(accountB.getId()).orElseThrow();
        assertThat(reloadedA.getBalance()).isEqualByComparingTo("150.00");
        assertThat(reloadedB.getBalance()).isEqualByComparingTo("600.00");
    }

    @Test
    @DisplayName("processBatchAsync executes CompletableFuture batch against PostgreSQL and isolates missing-account failure")
    void testProcessBatchAsyncExecutesAndIsolatesFailuresInPostgres() {
        Account accountA = createTemporaryAccount(new BigDecimal("1000.00"));
        Account accountB = createTemporaryAccount(new BigDecimal("500.00"));

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, accountA.getId(), accountB.getId(),
                        new BigDecimal("300.00"), "Async transfer A->B"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, 999999L, null,
                        new BigDecimal("25.00"), "Missing account withdrawal"),
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, accountA.getId(), null,
                        new BigDecimal("150.00"), "Async deposit A")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatchAsync(request);

        assertThat(response.getTotalItems()).isEqualTo(3);
        assertThat(response.getSuccessCount()).isEqualTo(2);
        assertThat(response.getFailedCount()).isEqualTo(1);
        assertThat(response.getResults()).hasSize(3);

        assertThat(response.getResults().get(0).getItemIndex()).isZero();
        assertThat(response.getResults().get(0).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);

        assertThat(response.getResults().get(1).getItemIndex()).isEqualTo(1);
        assertThat(response.getResults().get(1).getStatus()).isEqualTo(BatchItemStatus.FAILED);
        assertThat(response.getResults().get(1).getErrorCode()).isEqualTo("RESOURCE_NOT_FOUND");

        assertThat(response.getResults().get(2).getItemIndex()).isEqualTo(2);
        assertThat(response.getResults().get(2).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);

        Account reloadedA = accountRepository.findById(accountA.getId()).orElseThrow();
        Account reloadedB = accountRepository.findById(accountB.getId()).orElseThrow();
        assertThat(reloadedA.getBalance()).isEqualByComparingTo("850.00");
        assertThat(reloadedB.getBalance()).isEqualByComparingTo("800.00");
    }

    @Test
    @DisplayName("Simultaneous batch submissions preserve per-batch isolation, ordering, and PostgreSQL balances")
    void testSimultaneousBatchSubmissionsPreserveIsolationAndBalancesInPostgres() throws Exception {
        Account accountA = createTemporaryAccount(new BigDecimal("2000.00"));
        Account accountB = createTemporaryAccount(new BigDecimal("1000.00"));
        Long idA = accountA.getId();
        Long idB = accountB.getId();

        BatchTransactionRequest batch1 = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, idA, null,
                        new BigDecimal("200.00"), "Batch1 deposit A"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, idA, idB,
                        new BigDecimal("150.00"), "Batch1 transfer A->B"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, idB, null,
                        new BigDecimal("100.00"), "Batch1 withdrawal B")
        ));

        BatchTransactionRequest batch2 = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, idB, null,
                        new BigDecimal("300.00"), "Batch2 deposit B"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, idB, idA,
                        new BigDecimal("250.00"), "Batch2 transfer B->A"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, idA, null,
                        new BigDecimal("50.00"), "Batch2 withdrawal A")
        ));

        ExecutorService callerPool = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        try {
            Future<BatchTransactionResponse> future1 = callerPool.submit(() -> {
                readyLatch.countDown();
                if (!startLatch.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to start batch1");
                }
                return batchTransactionService.processBatch(batch1);
            });
            Future<BatchTransactionResponse> future2 = callerPool.submit(() -> {
                readyLatch.countDown();
                if (!startLatch.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to start batch2");
                }
                return batchTransactionService.processBatchAsync(batch2);
            });

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            BatchTransactionResponse response1 = future1.get(30, TimeUnit.SECONDS);
            BatchTransactionResponse response2 = future2.get(30, TimeUnit.SECONDS);

            for (BatchTransactionResponse response : List.of(response1, response2)) {
                assertThat(response.getTotalItems()).isEqualTo(3);
                assertThat(response.getSuccessCount()).isEqualTo(3);
                assertThat(response.getFailedCount()).isZero();
                assertThat(response.getResults()).hasSize(3);
                for (int i = 0; i < 3; i++) {
                    assertThat(response.getResults().get(i).getItemIndex()).isEqualTo(i);
                    assertThat(response.getResults().get(i).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);
                    assertThat(response.getResults().get(i).getTransactionReference()).isNotBlank();
                }
            }

            Account reloadedA = accountRepository.findById(idA).orElseThrow();
            Account reloadedB = accountRepository.findById(idB).orElseThrow();
            assertThat(reloadedA.getBalance()).isEqualByComparingTo("2250.00");
            assertThat(reloadedB.getBalance()).isEqualByComparingTo("1100.00");
        } finally {
            startLatch.countDown();
            callerPool.shutdown();
            boolean wasInterrupted = Thread.interrupted();
            try {
                if (!callerPool.awaitTermination(15, TimeUnit.SECONDS)) {
                    callerPool.shutdownNow();
                    callerPool.awaitTermination(5, TimeUnit.SECONDS);
                }
            } finally {
                if (wasInterrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    @Test
    @DisplayName("Contended 9-item batch (>4 workers) preserves order, lock safety, and exact PostgreSQL balances")
    void testContendedMultiItemBatchPreservesOrderAndLockSafetyInPostgres() {
        Account accountA = createTemporaryAccount(new BigDecimal("1000.00"));
        Account accountB = createTemporaryAccount(new BigDecimal("1000.00"));
        Long idA = accountA.getId();
        Long idB = accountB.getId();

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, idA, null,
                        new BigDecimal("200.00"), "Item 0 deposit A"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, idA, null,
                        new BigDecimal("50000.00"), "Item 1 overdraw A"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, idA, idB,
                        new BigDecimal("150.00"), "Item 2 transfer A->B"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, idB, idA,
                        new BigDecimal("100.00"), "Item 3 transfer B->A"),
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, idB, null,
                        new BigDecimal("300.00"), "Item 4 deposit B"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, idA, null,
                        new BigDecimal("50.00"), "Item 5 withdrawal A"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, idA, idB,
                        new BigDecimal("75.00"), "Item 6 transfer A->B"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, idB, idA,
                        new BigDecimal("125.00"), "Item 7 transfer B->A"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, idB, null,
                        new BigDecimal("80.00"), "Item 8 withdrawal B")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatch(request);

        assertThat(response.getTotalItems()).isEqualTo(9);
        assertThat(response.getSuccessCount()).isEqualTo(8);
        assertThat(response.getFailedCount()).isEqualTo(1);
        assertThat(response.getResults()).hasSize(9);

        for (int i = 0; i < 9; i++) {
            assertThat(response.getResults().get(i).getItemIndex()).isEqualTo(i);
            if (i == 1) {
                assertThat(response.getResults().get(i).getStatus()).isEqualTo(BatchItemStatus.FAILED);
                assertThat(response.getResults().get(i).getErrorCode()).isEqualTo("INSUFFICIENT_FUNDS");
            } else {
                assertThat(response.getResults().get(i).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);
                assertThat(response.getResults().get(i).getTransactionReference()).isNotBlank();
            }
        }

        Account reloadedA = accountRepository.findById(idA).orElseThrow();
        Account reloadedB = accountRepository.findById(idB).orElseThrow();
        assertThat(reloadedA.getBalance()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
        assertThat(reloadedB.getBalance()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
        assertThat(reloadedA.getBalance()).isEqualByComparingTo("1150.00");
        assertThat(reloadedB.getBalance()).isEqualByComparingTo("1220.00");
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
