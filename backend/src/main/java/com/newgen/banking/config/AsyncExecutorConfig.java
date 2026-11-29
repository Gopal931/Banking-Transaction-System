package com.newgen.banking.config;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Spring configuration for the bounded transaction worker thread pool
 * used by concurrent batch transaction processing.
 */
@Configuration
public class AsyncExecutorConfig {

    private static final Logger log = LoggerFactory.getLogger(AsyncExecutorConfig.class);
    private static final int CORE_POOL_SIZE = 4;
    private static final int MAX_POOL_SIZE = 4;
    private static final long KEEP_ALIVE_SECONDS = 0L;
    private static final int QUEUE_CAPACITY = 100;
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 30;

    private ExecutorService transactionExecutor;

    @Bean(name = "transactionExecutor")
    public ExecutorService transactionExecutor() {
        AtomicInteger threadCounter = new AtomicInteger(1);
        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable, "transaction-worker-" + threadCounter.getAndIncrement());
            thread.setDaemon(false);
            return thread;
        };
        this.transactionExecutor = new ThreadPoolExecutor(
                CORE_POOL_SIZE,
                MAX_POOL_SIZE,
                KEEP_ALIVE_SECONDS,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                threadFactory,
                new ThreadPoolExecutor.AbortPolicy()
        );
        return this.transactionExecutor;
    }

    @PreDestroy
    public void shutdownTransactionExecutor() {
        if (transactionExecutor == null) {
            return;
        }
        log.info("Shutting down transactionExecutor...");
        transactionExecutor.shutdown();
        try {
            if (!transactionExecutor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                log.warn("transactionExecutor did not terminate within {}s; forcing shutdownNow()",
                        SHUTDOWN_TIMEOUT_SECONDS);
                transactionExecutor.shutdownNow();
                if (!transactionExecutor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    log.error("transactionExecutor did not terminate cleanly after shutdownNow()");
                }
            }
        } catch (InterruptedException ie) {
            transactionExecutor.shutdownNow();
            Thread.currentThread().interrupt();
            log.warn("Interrupted while shutting down transactionExecutor");
        }
    }
}
