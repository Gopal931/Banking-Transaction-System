package com.newgen.banking.service;

import com.newgen.banking.controller.TransactionController;
import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.GlobalExceptionHandler;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.TransactionAudit;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.repository.TransactionAuditRepository;
import com.newgen.banking.security.AuthenticatedUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full-stack PostgreSQL integration tests verifying the production transaction flow:
 * TransactionController -> IdempotentTransactionService -> ConcurrentTransactionProcessor
 * -> transactionExecutor -> TransactionService -> PostgreSQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class ConcurrentTransactionProcessorIntegrationTest {

    private static final long LATCH_TIMEOUT_SECONDS = 10L;
    private static final long FUTURE_TIMEOUT_SECONDS = 30L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IdempotentTransactionService idempotentTransactionService;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private FailedTransactionService failedTransactionService;

    @Autowired
    private GlobalExceptionHandler globalExceptionHandler;

    @Autowired
    @Qualifier("transactionExecutor")
    private ExecutorService transactionExecutor;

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
    @DisplayName("1. Concurrent deposits through production processor preserve exact final balance")
    void testConcurrentDepositsThroughProductionProcessor() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        Long accountId = account.getId();
        BigDecimal depositAmount = new BigDecimal("250.00");
        int count = 6;

        List<Callable<IdempotentTransactionService.IdempotentOutcome>> tasks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int idx = i;
            tasks.add(() -> idempotentTransactionService.deposit(
                    new DepositRequest(accountId, depositAmount, "Concurrent processor deposit " + idx),
                    null));
        }

        List<TaskOutcome<IdempotentTransactionService.IdempotentOutcome>> outcomes = runConcurrently(tasks);
        assertThat(outcomes).hasSize(count);
        assertThat(outcomes).allMatch(TaskOutcome::isSuccess);

        Account reloaded = accountRepository.findById(accountId).orElseThrow();
        assertThat(reloaded.getBalance()).isEqualByComparingTo("2500.00");

        List<BankTransaction> txs = bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent();
        assertThat(txs).hasSize(count);
        assertThat(txs).allMatch(tx -> "DEPOSIT".equals(tx.getTransactionType()));

        List<TransactionAudit> audits = transactionAuditRepository.findByAccountId(accountId);
        assertThat(audits).hasSize(count);
        assertThat(audits).allMatch(a -> "CREDIT".equals(a.getActionType()));
    }

    @Test
    @DisplayName("2. Concurrent withdrawals through production processor never produce a negative balance")
    void testConcurrentWithdrawalsNeverProduceNegativeBalance() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        Long accountId = account.getId();
        BigDecimal withdrawalAmount = new BigDecimal("300.00");
        int attempts = 5;

        List<Callable<IdempotentTransactionService.IdempotentOutcome>> tasks = new ArrayList<>(attempts);
        for (int i = 0; i < attempts; i++) {
            int idx = i;
            tasks.add(() -> idempotentTransactionService.withdraw(
                    new WithdrawRequest(accountId, withdrawalAmount, "Concurrent processor withdrawal " + idx),
                    null));
        }

        List<TaskOutcome<IdempotentTransactionService.IdempotentOutcome>> outcomes = runConcurrently(tasks);
        List<IdempotentTransactionService.IdempotentOutcome> successes = outcomes.stream()
                .filter(TaskOutcome::isSuccess)
                .map(TaskOutcome::value)
                .toList();
        List<Throwable> failures = outcomes.stream()
                .filter(o -> !o.isSuccess())
                .map(TaskOutcome::error)
                .toList();

        assertThat(successes).hasSize(3);
        assertThat(failures).hasSize(2);
        assertThat(failures).allSatisfy(err -> assertThat(err).isInstanceOf(InsufficientFundsException.class));

        Account reloaded = accountRepository.findById(accountId).orElseThrow();
        assertThat(reloaded.getBalance()).isEqualByComparingTo("100.00");
        assertThat(reloaded.getBalance()).isGreaterThanOrEqualTo(BigDecimal.ZERO);

        List<BankTransaction> txs = bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent();
        assertThat(txs).hasSize(3);
        assertThat(txs).allMatch(tx -> "WITHDRAWAL".equals(tx.getTransactionType()));

        List<TransactionAudit> audits = transactionAuditRepository.findByAccountId(accountId);
        assertThat(audits).hasSize(3);
        assertThat(audits).allMatch(a -> "DEBIT".equals(a.getActionType()));
    }

    @Test
    @DisplayName("3. Mandatory scenario: initial balance 10000, simultaneous withdrawals 7000 and 5000 - exactly one succeeds")
    void testMandatorySimultaneousWithdrawals7000And5000On10000() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("10000.00"));
        Long accountId = account.getId();

        List<Callable<IdempotentTransactionService.IdempotentOutcome>> tasks = List.of(
                () -> idempotentTransactionService.withdraw(
                        new WithdrawRequest(accountId, new BigDecimal("7000.00"), "Mandatory withdrawal 7000"),
                        null),
                () -> idempotentTransactionService.withdraw(
                        new WithdrawRequest(accountId, new BigDecimal("5000.00"), "Mandatory withdrawal 5000"),
                        null)
        );

        List<TaskOutcome<IdempotentTransactionService.IdempotentOutcome>> outcomes = runConcurrently(tasks);
        List<TransactionResponse> successes = outcomes.stream()
                .filter(TaskOutcome::isSuccess)
                .map(o -> o.value().response())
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
    }

    @Test
    @DisplayName("4. Concurrent bidirectional transfers through production processor preserve total balance and avoid deadlock")
    void testConcurrentBidirectionalTransfersPreserveTotalAndAvoidDeadlock() throws Exception {
        Account accountA = createTemporaryAccount(new BigDecimal("5000.00"));
        Account accountB = createTemporaryAccount(new BigDecimal("5000.00"));
        Long idA = accountA.getId();
        Long idB = accountB.getId();

        int pairs = 4; // 4 A->B and 4 B->A = 8 transfers
        List<Callable<IdempotentTransactionService.IdempotentOutcome>> tasks = new ArrayList<>(pairs * 2);
        for (int i = 0; i < pairs; i++) {
            int idx = i;
            tasks.add(() -> idempotentTransactionService.transfer(
                    new TransferRequest(idA, idB, new BigDecimal("100.00"), "Transfer A->B " + idx),
                    null));
            tasks.add(() -> idempotentTransactionService.transfer(
                    new TransferRequest(idB, idA, new BigDecimal("50.00"), "Transfer B->A " + idx),
                    null));
        }

        List<TaskOutcome<IdempotentTransactionService.IdempotentOutcome>> outcomes = runConcurrently(tasks);
        assertThat(outcomes).hasSize(pairs * 2);
        assertThat(outcomes).allMatch(TaskOutcome::isSuccess);

        Account reloadedA = accountRepository.findById(idA).orElseThrow();
        Account reloadedB = accountRepository.findById(idB).orElseThrow();
        assertThat(reloadedA.getBalance()).isEqualByComparingTo("4800.00");
        assertThat(reloadedB.getBalance()).isEqualByComparingTo("5200.00");
        assertThat(reloadedA.getBalance().add(reloadedB.getBalance())).isEqualByComparingTo("10000.00");

        List<BankTransaction> txsA = bankTransactionRepository.findByAccountId(idA, Pageable.unpaged()).getContent();
        assertThat(txsA).hasSize(pairs * 2);
        assertThat(txsA).allMatch(tx -> "TRANSFER".equals(tx.getTransactionType()));

        assertThat(transactionAuditRepository.findByAccountId(idA)).hasSize(pairs * 2);
        assertThat(transactionAuditRepository.findByAccountId(idB)).hasSize(pairs * 2);
    }

    @Test
    @DisplayName("5 & 6. Concurrent identical requests with same Idempotency-Key create one transaction and replay")
    void testConcurrentIdenticalIdempotentRequestsCreateOnceAndReplay() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        Long accountId = account.getId();
        String sharedKey = "proc-idem-" + UUID.randomUUID();
        DepositRequest request = new DepositRequest(accountId, new BigDecimal("400.00"), "Idempotent processor deposit");

        int threadCount = 4;
        List<Callable<IdempotentTransactionService.IdempotentOutcome>> tasks = new ArrayList<>(threadCount);
        for (int i = 0; i < threadCount; i++) {
            tasks.add(() -> idempotentTransactionService.deposit(request, sharedKey));
        }

        List<TaskOutcome<IdempotentTransactionService.IdempotentOutcome>> outcomes = runConcurrently(tasks);
        assertThat(outcomes).hasSize(threadCount);
        assertThat(outcomes).allMatch(TaskOutcome::isSuccess);

        List<IdempotentTransactionService.IdempotentOutcome> values = outcomes.stream()
                .map(TaskOutcome::value)
                .toList();
        Long txId = values.get(0).response().getId();
        String txRef = values.get(0).response().getTransactionReference();

        assertThat(values).allSatisfy(o -> {
            assertThat(o.response().getId()).isEqualTo(txId);
            assertThat(o.response().getTransactionReference()).isEqualTo(txRef);
        });
        assertThat(values.stream().filter(o -> !o.replayed()).count()).isEqualTo(1L);
        assertThat(values.stream().filter(IdempotentTransactionService.IdempotentOutcome::replayed).count())
                .isEqualTo(threadCount - 1L);

        assertThat(accountRepository.findById(accountId).orElseThrow().getBalance())
                .isEqualByComparingTo("1400.00");
        assertThat(bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent()).hasSize(1);
        assertThat(transactionAuditRepository.findByAccountId(accountId)).hasSize(1);
    }

    @Test
    @DisplayName("7. Conflicting concurrent HTTP requests using same Idempotency-Key return HTTP 409")
    void testConflictingConcurrentHttpRequestsReturn409() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        Long accountId = account.getId();
        Long ownerCustomerId = account.getCustomer().getId();
        String sharedKey = "proc-conflict-" + UUID.randomUUID();

        String payloadA = """
                {"accountId": %d, "amount": 200.00, "description": "Deposit A"}
                """.formatted(accountId);
        String payloadB = """
                {"accountId": %d, "amount": 350.00, "description": "Deposit B"}
                """.formatted(accountId);

        List<Callable<Integer>> httpTasks = List.of(
                () -> performDepositStatus(sharedKey, payloadA, ownerCustomerId),
                () -> performDepositStatus(sharedKey, payloadB, ownerCustomerId)
        );

        List<TaskOutcome<Integer>> outcomes = runConcurrently(httpTasks);
        assertThat(outcomes).hasSize(2);
        assertThat(outcomes).allMatch(TaskOutcome::isSuccess);

        List<Integer> statuses = outcomes.stream().map(TaskOutcome::value).toList();
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);

        List<BankTransaction> txs = bankTransactionRepository.findByAccountId(accountId, Pageable.unpaged()).getContent();
        assertThat(txs).hasSize(1);
        BigDecimal committedAmount = txs.get(0).getAmount();
        assertThat(accountRepository.findById(accountId).orElseThrow().getBalance())
                .isEqualByComparingTo(new BigDecimal("1000.00").add(committedAmount));
    }

    @Test
    @DisplayName("8. Executor saturation produces HTTP 503 Service Unavailable")
    void testExecutorSaturationProducesHttp503() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        CountDownLatch workersStarted = new CountDownLatch(4);
        CountDownLatch releaseWorkers = new CountDownLatch(1);
        List<Future<?>> saturatingFutures = new ArrayList<>();

        try {
            // Fill all 4 worker threads
            for (int i = 0; i < 4; i++) {
                saturatingFutures.add(transactionExecutor.submit(() -> {
                    workersStarted.countDown();
                    try {
                        releaseWorkers.await(15, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }));
            }
            assertThat(workersStarted.await(5, TimeUnit.SECONDS)).isTrue();

            // Fill all 100 bounded queue slots
            for (int i = 0; i < 100; i++) {
                saturatingFutures.add(transactionExecutor.submit(() -> {
                    try {
                        releaseWorkers.await(15, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }));
            }

            String payload = """
                    {"accountId": %d, "amount": 50.00, "description": "Saturated deposit"}
                    """.formatted(account.getId());

            mockMvc.perform(post("/api/transactions/deposit")
                            .with(authenticatedCustomer(account.getCustomer().getId()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value(503))
                    .andExpect(jsonPath("$.error").value("Service Unavailable"))
                    .andExpect(jsonPath("$.message").value("Transaction service is currently busy. Please retry later."));

            assertThat(accountRepository.findById(account.getId()).orElseThrow().getBalance())
                    .isEqualByComparingTo("1000.00");
        } finally {
            releaseWorkers.countDown();
            for (Future<?> future : saturatingFutures) {
                future.get(15, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    @DisplayName("9. Timeout produces HTTP 504 without falsely claiming underlying database rollback")
    void testTimeoutProducesHttp504WithoutFalselyClaimingRollback() throws Exception {
        Account account = createTemporaryAccount(new BigDecimal("1000.00"));
        CountDownLatch workerCompleted = new CountDownLatch(1);

        TransactionService delayedTransactionService = new TransactionService(
                accountRepository, bankTransactionRepository, transactionAuditRepository) {
            @Override
            public TransactionResponse deposit(DepositRequest request, String idempotencyKey) {
                try {
                    Thread.sleep(250L);
                    return transactionService.deposit(request, idempotencyKey);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted during delayed deposit test", ex);
                } finally {
                    workerCompleted.countDown();
                }
            }
        };

        ConcurrentTransactionProcessor shortTimeoutProcessor =
                new ConcurrentTransactionProcessor(transactionExecutor, 50L);
        IdempotentTransactionService timeoutOrchestrator =
                new IdempotentTransactionService(
                        delayedTransactionService, shortTimeoutProcessor, failedTransactionService);
        TransactionController controller =
                new TransactionController(transactionService, timeoutOrchestrator);
        MockMvc timeoutMockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(globalExceptionHandler)
                .build();

        String payload = """
                {"accountId": %d, "amount": 125.00, "description": "Slow deposit timeout"}
                """.formatted(account.getId());

        timeoutMockMvc.perform(post("/api/transactions/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.status").value(504))
                .andExpect(jsonPath("$.error").value("Gateway Timeout"))
                .andExpect(jsonPath("$.message").value(
                        "Transaction processing timed out. Please check transaction status before retrying."));

        assertThat(workerCompleted.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("10. Concurrent duplicate TRANSFER requests with same Idempotency-Key execute once and create no failed record")
    void testConcurrentDuplicateTransferIdempotencyKeyExecutesOnce() throws Exception {
        Account source = createTemporaryAccount(new BigDecimal("2000.00"));
        Account target = createTemporaryAccount(new BigDecimal("1000.00"));
        Long sourceId = source.getId();
        Long targetId = target.getId();
        String sharedKey = "proc-xfer-idem-" + UUID.randomUUID();
        TransferRequest request = new TransferRequest(
                sourceId, targetId, new BigDecimal("450.00"), "Concurrent idempotent transfer");

        List<Callable<IdempotentTransactionService.IdempotentOutcome>> tasks = List.of(
                () -> idempotentTransactionService.transfer(request, sharedKey),
                () -> idempotentTransactionService.transfer(request, sharedKey)
        );

        List<TaskOutcome<IdempotentTransactionService.IdempotentOutcome>> outcomes = runConcurrently(tasks);
        assertThat(outcomes).hasSize(2);
        assertThat(outcomes).allMatch(TaskOutcome::isSuccess);

        List<IdempotentTransactionService.IdempotentOutcome> values = outcomes.stream()
                .map(TaskOutcome::value)
                .toList();
        Long txId = values.get(0).response().getId();
        String txRef = values.get(0).response().getTransactionReference();

        assertThat(values).allSatisfy(o -> {
            assertThat(o.response().getId()).isEqualTo(txId);
            assertThat(o.response().getTransactionReference()).isEqualTo(txRef);
        });
        assertThat(values.stream().filter(o -> !o.replayed()).count()).isEqualTo(1L);
        assertThat(values.stream().filter(IdempotentTransactionService.IdempotentOutcome::replayed).count())
                .isEqualTo(1L);

        assertThat(accountRepository.findById(sourceId).orElseThrow().getBalance())
                .isEqualByComparingTo("1550.00");
        assertThat(accountRepository.findById(targetId).orElseThrow().getBalance())
                .isEqualByComparingTo("1450.00");

        List<BankTransaction> txs = bankTransactionRepository.findByAccountId(sourceId, Pageable.unpaged()).getContent();
        assertThat(txs).hasSize(1);
        assertThat(txs.get(0).getTransactionType()).isEqualTo("TRANSFER");

        List<TransactionAudit> sourceAudits = transactionAuditRepository.findByAccountId(sourceId);
        List<TransactionAudit> targetAudits = transactionAuditRepository.findByAccountId(targetId);
        assertThat(sourceAudits).hasSize(1);
        assertThat(sourceAudits.get(0).getActionType()).isEqualTo("DEBIT");
        assertThat(targetAudits).hasSize(1);
        assertThat(targetAudits.get(0).getActionType()).isEqualTo("CREDIT");

        Integer failedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM failed_transaction WHERE source_account_id = ? OR target_account_id = ?",
                Integer.class, sourceId, targetId);
        assertThat(failedCount).isZero();
    }

    @Test
    @DisplayName("11. Real Spring MVC GET /api/transactions/not-a-number returns HTTP 400 ErrorResponse safely")
    void testRealSpringMvcTypeMismatchReturns400Safely() throws Exception {
        mockMvc.perform(get("/api/transactions/not-a-number")
                        .with(authenticatedCustomer(1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Invalid request parameter or path variable"))
                .andExpect(jsonPath("$.message").value(not(containsString("NumberFormatException"))))
                .andExpect(jsonPath("$.message").value(not(containsString("jdbc:"))))
                .andExpect(jsonPath("$.message").value(not(containsString("SELECT"))));
    }

    private int performDepositStatus(String idempotencyKey, String payload, Long customerId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/transactions/deposit")
                        .with(authenticatedCustomer(customerId))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andReturn();
        return result.getResponse().getStatus();
    }

    private RequestPostProcessor authenticatedCustomer(Long customerId) {
        AuthenticatedUserPrincipal principal = new AuthenticatedUserPrincipal(1L, customerId, "CUSTOMER");
        return authentication(new UsernamePasswordAuthenticationToken(
                principal,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
        ));
    }

    private <T> List<TaskOutcome<T>> runConcurrently(List<Callable<T>> tasks) throws Exception {
        ExecutorService callers = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch readyLatch = new CountDownLatch(tasks.size());
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<TaskOutcome<T>>> futures = new ArrayList<>(tasks.size());

        try {
            for (Callable<T> task : tasks) {
                futures.add(callers.submit(() -> {
                    readyLatch.countDown();
                    if (!startLatch.await(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent start latch");
                    }
                    try {
                        return TaskOutcome.success(task.call());
                    } catch (Throwable ex) {
                        return TaskOutcome.failure(ex);
                    }
                }));
            }

            assertThat(readyLatch.await(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            List<TaskOutcome<T>> outcomes = new ArrayList<>(tasks.size());
            for (Future<TaskOutcome<T>> future : futures) {
                try {
                    outcomes.add(future.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS));
                } catch (ExecutionException ex) {
                    throw new AssertionError("Concurrent test harness failed unexpectedly", ex.getCause());
                }
            }
            return outcomes;
        } finally {
            startLatch.countDown();
            callers.shutdownNow();
            callers.awaitTermination(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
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
