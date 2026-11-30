package com.newgen.banking.service;

import com.newgen.banking.exception.TransactionTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Executes individual banking transaction operations on the bounded Spring-managed
 * {@code transactionExecutor} while preserving caller-side exception types and
 * worker-thread {@code @Transactional} boundaries.
 */
@Service
public class ConcurrentTransactionProcessor {

    private static final Logger log = LoggerFactory.getLogger(ConcurrentTransactionProcessor.class);
    static final long DEFAULT_TIMEOUT_MILLIS = 60_000L;

    private final ExecutorService transactionExecutor;
    private final long timeoutMillis;

    @Autowired
    public ConcurrentTransactionProcessor(
            @Qualifier("transactionExecutor") ExecutorService transactionExecutor) {
        this(transactionExecutor, DEFAULT_TIMEOUT_MILLIS);
    }

    ConcurrentTransactionProcessor(ExecutorService transactionExecutor, long timeoutMillis) {
        this.transactionExecutor = Objects.requireNonNull(
                transactionExecutor, "transactionExecutor must not be null");
        if (timeoutMillis <= 0L) {
            throw new IllegalArgumentException("timeoutMillis must be positive");
        }
        this.timeoutMillis = timeoutMillis;
    }

    /**
     * Submits a single transaction operation to the bounded executor and waits up to
     * the configured timeout for completion.
     *
     * <p>Note: Calling {@code future.cancel(true)} on timeout or interruption signals
     * thread interruption to the worker, but does not guarantee that an already-running
     * database transaction has rolled back before this method returns.
     */
    public <T> T execute(Supplier<T> operation) {
        Objects.requireNonNull(operation, "operation must not be null");

        final Map<String, String> callerContext = MDC.getCopyOfContextMap();
        final Future<T> future;
        try {
            future = transactionExecutor.submit(() -> {
                Map<String, String> previousWorkerContext = MDC.getCopyOfContextMap();
                try {
                    if (callerContext != null) {
                        MDC.setContextMap(callerContext);
                    } else {
                        MDC.clear();
                    }
                    return operation.get();
                } finally {
                    if (previousWorkerContext != null) {
                        MDC.setContextMap(previousWorkerContext);
                    } else {
                        MDC.clear();
                    }
                }
            });
        } catch (RejectedExecutionException ex) {
            log.warn("Transaction task rejected by bounded transactionExecutor");
            throw ex;
        }

        try {
            return future.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            log.warn("Transaction execution timed out after {} ms", timeoutMillis);
            throw new TransactionTimeoutException(
                    "Transaction execution timed out after " + timeoutMillis + " ms", ex);
        } catch (InterruptedException ex) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            log.warn("Interrupted while waiting for transaction execution");
            throw new IllegalStateException("Transaction execution was interrupted", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeEx) {
                throw runtimeEx;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(
                    "Transaction execution failed with unexpected checked exception",
                    cause != null ? cause : ex);
        }
    }
}
