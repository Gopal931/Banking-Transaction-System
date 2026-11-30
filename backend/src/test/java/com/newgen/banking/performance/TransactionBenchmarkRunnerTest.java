package com.newgen.banking.performance;

import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.Customer;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.service.TransactionService;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 50,000-transaction PostgreSQL performance benchmark comparing 1, 5, 10, and 20 workers.
 * Disabled during normal Maven test runs; requires both DB_PASSWORD and -DrunBenchmark=true.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.format_sql=false"
})
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
@EnabledIfSystemProperty(named = "runBenchmark", matches = "true")
class TransactionBenchmarkRunnerTest {

    private static final Logger log = LoggerFactory.getLogger(TransactionBenchmarkRunnerTest.class);

    private static final int WARMUP_TRANSACTIONS = 500;
    private static final int WARMUP_WORKERS = 4;
    private static final int WARMUP_ACCOUNT_POOL_SIZE = 10;
    private static final long WARMUP_SEED = 20261130L;

    private static final int TOTAL_TRANSACTIONS = 50_000;
    private static final int ACCOUNT_POOL_SIZE = 60;
    private static final int QUEUE_CAPACITY = 100;
    private static final int MAX_QUEUED_HEADROOM = 80;
    private static final long WORKLOAD_SEED = 20261129L;
    private static final long HIKARI_SAMPLE_INTERVAL_MS = 50L;
    private static final long OVERALL_TIMEOUT_MINUTES = 30L;
    private static final BigDecimal INITIAL_BALANCE = new BigDecimal("1000000.00");
    private static final int[] WORKER_COUNTS = {1, 5, 10, 20};

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("Benchmark 50,000 transactions across 1, 5, 10, and 20 worker threads")
    void runFiftyThousandTransactionBenchmark() throws InterruptedException {
        runWarmupPhase();

        List<WorkloadOp> workload = generateDeterministicWorkload(
                TOTAL_TRANSACTIONS, ACCOUNT_POOL_SIZE, WORKLOAD_SEED);
        List<BenchmarkResult> results = new ArrayList<>(WORKER_COUNTS.length);

        for (int workerCount : WORKER_COUNTS) {
            BenchmarkResult result = executeBenchmarkForWorkers(workerCount, workload);
            results.add(result);

            assertThat(result.executorTerminated()).isTrue();
            assertThat(result.completedCount()).isEqualTo(TOTAL_TRANSACTIONS);
            assertThat(result.successCount() + result.failedCount()).isEqualTo(TOTAL_TRANSACTIONS);
        }

        System.out.println();
        System.out.println("=== 50,000-Transaction Benchmark Summary (CSV) ===");
        System.out.println("workerCount,totalTransactions,successCount,failedCount,elapsedMillis,tps,maxActiveConnections,maxIdleConnections,maxThreadsAwaitingConnection");
        for (BenchmarkResult r : results) {
            System.out.printf("%d,%d,%d,%d,%d,%.2f,%d,%d,%d%n",
                    r.workerCount(),
                    r.totalTransactions(),
                    r.successCount(),
                    r.failedCount(),
                    r.elapsedMillis(),
                    r.tps(),
                    r.maxActiveConnections(),
                    r.maxIdleConnections(),
                    r.maxThreadsAwaitingConnection());
        }
        System.out.println("==================================================");
    }

    private void runWarmupPhase() throws InterruptedException {
        List<WorkloadOp> warmupWorkload = generateDeterministicWorkload(
                WARMUP_TRANSACTIONS, WARMUP_ACCOUNT_POOL_SIZE, WARMUP_SEED);
        BenchmarkResult warmupResult = executeWorkload(
                WARMUP_WORKERS, WARMUP_ACCOUNT_POOL_SIZE, warmupWorkload, "warmup");
        assertThat(warmupResult.executorTerminated()).isTrue();
        assertThat(warmupResult.completedCount()).isEqualTo(WARMUP_TRANSACTIONS);
        log.info("Warmup completed (excluded from measured TPS): tx={}, elapsedMs={}",
                warmupResult.completedCount(), warmupResult.elapsedMillis());
    }

    private BenchmarkResult executeBenchmarkForWorkers(int workerCount, List<WorkloadOp> workload)
            throws InterruptedException {
        BenchmarkResult result = executeWorkload(
                workerCount, ACCOUNT_POOL_SIZE, workload, "w" + workerCount);

        log.info("Benchmark completed: workers={}, success={}, failed={}, elapsedMs={}, tps={}, maxActive={}, maxIdle={}, maxAwaiting={}, terminated={}",
                result.workerCount(), result.successCount(), result.failedCount(),
                result.elapsedMillis(), String.format("%.2f", result.tps()),
                result.maxActiveConnections(), result.maxIdleConnections(),
                result.maxThreadsAwaitingConnection(), result.executorTerminated());

        return result;
    }

    private BenchmarkResult executeWorkload(
            int workerCount, int accountPoolSize, List<WorkloadOp> workload, String runLabel)
            throws InterruptedException {

        int totalOps = workload.size();
        Customer benchmarkCustomer = createBenchmarkCustomer(runLabel);
        List<Long> accountIds = createBenchmarkAccounts(benchmarkCustomer, accountPoolSize);

        ThreadPoolExecutor executor = createBoundedExecutor(workerCount, runLabel);
        boolean executorTerminated = false;

        try {
            AtomicInteger successCount = new AtomicInteger(0);
            AtomicInteger failedCount = new AtomicInteger(0);
            CountDownLatch completionLatch = new CountDownLatch(totalOps);
            Semaphore inFlightPermits = new Semaphore(workerCount + MAX_QUEUED_HEADROOM);
            HikariPoolMXBean poolBean = resolveHikariPoolMXBean();

            long startNanos = System.nanoTime();

            for (WorkloadOp op : workload) {
                inFlightPermits.acquire();
                try {
                    executor.execute(() -> {
                        try {
                            executeOperation(op, accountIds);
                            successCount.incrementAndGet();
                        } catch (RuntimeException ex) {
                            failedCount.incrementAndGet();
                        } finally {
                            inFlightPermits.release();
                            completionLatch.countDown();
                        }
                    });
                } catch (RejectedExecutionException rejected) {
                    inFlightPermits.release();
                    failedCount.incrementAndGet();
                    completionLatch.countDown();
                }
            }

            int maxActiveConnections = 0;
            int maxIdleConnections = 0;
            int maxThreadsAwaiting = 0;
            long deadlineNanos = System.nanoTime() + TimeUnit.MINUTES.toNanos(OVERALL_TIMEOUT_MINUTES);

            while (true) {
                if (poolBean != null) {
                    maxActiveConnections = Math.max(maxActiveConnections, poolBean.getActiveConnections());
                    maxIdleConnections = Math.max(maxIdleConnections, poolBean.getIdleConnections());
                    maxThreadsAwaiting = Math.max(maxThreadsAwaiting, poolBean.getThreadsAwaitingConnection());
                }
                if (completionLatch.await(HIKARI_SAMPLE_INTERVAL_MS, TimeUnit.MILLISECONDS)) {
                    break;
                }
                if (System.nanoTime() >= deadlineNanos) {
                    throw new IllegalStateException(
                            "Run '" + runLabel + "' did not complete all " + totalOps
                                    + " transactions within " + OVERALL_TIMEOUT_MINUTES + " minutes");
                }
            }

            long elapsedNanos = System.nanoTime() - startNanos;
            executorTerminated = shutdownExecutorSafely(executor);

            long completed = (long) successCount.get() + failedCount.get();
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(elapsedNanos);
            double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
            double tps = elapsedSeconds > 0 ? completed / elapsedSeconds : 0.0;

            return new BenchmarkResult(
                    workerCount,
                    totalOps,
                    successCount.get(),
                    failedCount.get(),
                    elapsedMillis,
                    tps,
                    maxActiveConnections,
                    maxIdleConnections,
                    maxThreadsAwaiting,
                    executorTerminated
            );
        } finally {
            if (!executor.isTerminated()) {
                executorTerminated = shutdownExecutorSafely(executor);
            }
            if (executorTerminated) {
                cleanupBenchmarkData(benchmarkCustomer.getId(), accountIds);
            } else {
                log.error("Skipping cleanup for customer {} because executor did not terminate cleanly",
                        benchmarkCustomer.getId());
            }
        }
    }

    private HikariPoolMXBean resolveHikariPoolMXBean() {
        if (dataSource instanceof HikariDataSource hikariDataSource) {
            return hikariDataSource.getHikariPoolMXBean();
        }
        try {
            if (dataSource.isWrapperFor(HikariDataSource.class)) {
                return dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
            }
        } catch (SQLException ex) {
            log.warn("Unable to unwrap HikariDataSource for pool metrics sampling");
        }
        return null;
    }

    private void executeOperation(WorkloadOp op, List<Long> accountIds) {
        Long sourceId = accountIds.get(op.sourceIndex());
        switch (op.type()) {
            case DEPOSIT -> transactionService.deposit(
                    new DepositRequest(sourceId, op.amount(), "Benchmark deposit"));
            case WITHDRAWAL -> transactionService.withdraw(
                    new WithdrawRequest(sourceId, op.amount(), "Benchmark withdrawal"));
            case TRANSFER -> {
                Long targetId = accountIds.get(op.targetIndex());
                transactionService.transfer(
                        new TransferRequest(sourceId, targetId, op.amount(), "Benchmark transfer"));
            }
        }
    }

    private List<WorkloadOp> generateDeterministicWorkload(int txCount, int accountPoolSize, long seed) {
        Random random = new Random(seed);
        WorkloadType[] types = WorkloadType.values();
        List<WorkloadOp> ops = new ArrayList<>(txCount);

        for (int i = 0; i < txCount; i++) {
            WorkloadType type = types[random.nextInt(types.length)];
            int sourceIdx = random.nextInt(accountPoolSize);
            int targetIdx = (sourceIdx + 1 + random.nextInt(accountPoolSize - 1)) % accountPoolSize;
            int cents = 100 + random.nextInt(2401); // 1.00 to 25.00
            BigDecimal amount = BigDecimal.valueOf(cents, 2).setScale(2, RoundingMode.HALF_UP);
            ops.add(new WorkloadOp(type, sourceIdx, targetIdx, amount));
        }

        return Collections.unmodifiableList(ops);
    }

    private Customer createBenchmarkCustomer(String runLabel) {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        Customer customer = new Customer(
                "Bench",
                runLabel,
                "bench-" + runLabel + "-" + token + "@benchmark.local",
                "+1-555-9999",
                "ACTIVE"
        );
        return customerRepository.save(customer);
    }

    private List<Long> createBenchmarkAccounts(Customer customer, int count) {
        List<Long> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String accountNumber = "BMK-" + UUID.randomUUID().toString().replace("-", "")
                    .substring(0, 16).toUpperCase();
            Account account = new Account(customer, accountNumber, "CHECKING", INITIAL_BALANCE, "USD", "ACTIVE");
            ids.add(accountRepository.save(account).getId());
        }
        return ids;
    }

    private void cleanupBenchmarkData(Long customerId, List<Long> accountIds) {
        if (accountIds == null || accountIds.isEmpty()) {
            return;
        }
        String placeholders = String.join(",", Collections.nCopies(accountIds.size(), "?"));
        Object[] idParams = accountIds.toArray();

        jdbcTemplate.update(
                "DELETE FROM transaction_audit WHERE account_id IN (" + placeholders + ")",
                idParams);

        Object[] twoSideParams = new Object[accountIds.size() * 2];
        System.arraycopy(idParams, 0, twoSideParams, 0, accountIds.size());
        System.arraycopy(idParams, 0, twoSideParams, accountIds.size(), accountIds.size());

        jdbcTemplate.update(
                "DELETE FROM bank_transaction WHERE source_account_id IN (" + placeholders
                        + ") OR target_account_id IN (" + placeholders + ")",
                twoSideParams);

        jdbcTemplate.update(
                "DELETE FROM account WHERE id IN (" + placeholders + ")",
                idParams);

        if (customerId != null) {
            jdbcTemplate.update("DELETE FROM customer WHERE id = ?", customerId);
        }
    }

    private ThreadPoolExecutor createBoundedExecutor(int workerCount, String runLabel) {
        AtomicInteger threadIndex = new AtomicInteger(1);
        ThreadFactory factory = runnable -> {
            Thread t = new Thread(runnable, "benchmark-" + runLabel + "-worker-" + threadIndex.getAndIncrement());
            t.setDaemon(false);
            return t;
        };
        return new ThreadPoolExecutor(
                workerCount,
                workerCount,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                factory,
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    private boolean shutdownExecutorSafely(ThreadPoolExecutor executor) {
        executor.shutdown();
        boolean wasInterrupted = Thread.interrupted();
        try {
            if (executor.awaitTermination(30, TimeUnit.SECONDS)) {
                return true;
            }
            executor.shutdownNow();
            return executor.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            executor.shutdownNow();
            wasInterrupted = true;
            return false;
        } finally {
            if (wasInterrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private enum WorkloadType {
        DEPOSIT,
        WITHDRAWAL,
        TRANSFER
    }

    private record WorkloadOp(WorkloadType type, int sourceIndex, int targetIndex, BigDecimal amount) {
    }

    private record BenchmarkResult(
            int workerCount,
            int totalTransactions,
            int successCount,
            int failedCount,
            long elapsedMillis,
            double tps,
            int maxActiveConnections,
            int maxIdleConnections,
            int maxThreadsAwaitingConnection,
            boolean executorTerminated) {

        long completedCount() {
            return (long) successCount + failedCount;
        }
    }
}
