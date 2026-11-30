package com.newgen.banking.service;

import com.newgen.banking.config.AsyncExecutorConfig;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.exception.TransactionTimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConcurrentTransactionProcessorTest {

    @Test
    @DisplayName("1. Executes operation on transactionExecutor worker thread and returns value")
    void testSuccessfulExecutionOnTransactionExecutorWorkerThread() {
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext(
                             AsyncExecutorConfig.class, ConcurrentTransactionProcessor.class)) {

            ConcurrentTransactionProcessor processor =
                    context.getBean(ConcurrentTransactionProcessor.class);
            AtomicReference<String> executingThreadName = new AtomicReference<>();

            String result = processor.execute(() -> {
                executingThreadName.set(Thread.currentThread().getName());
                return "TXN-OK";
            });

            assertThat(result).isEqualTo("TXN-OK");
            assertThat(executingThreadName.get()).startsWith("transaction-worker-");
        }
    }

    @Test
    @DisplayName("2. Propagates original domain exceptions without wrapping")
    void testDomainExceptionPropagation() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            ConcurrentTransactionProcessor processor =
                    new ConcurrentTransactionProcessor(executor, 5_000L);

            assertThatThrownBy(() -> processor.execute(() -> {
                throw new InsufficientFundsException("Insufficient balance");
            }))
                    .isInstanceOf(InsufficientFundsException.class)
                    .hasMessage("Insufficient balance");

            assertThatThrownBy(() -> processor.execute(() -> {
                throw new ConflictException("Account is frozen");
            }))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage("Account is frozen");

            assertThatThrownBy(() -> processor.execute(() -> {
                throw new ResourceNotFoundException("Account not found");
            }))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("Account not found");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("3. Propagates unexpected runtime exceptions without losing original type")
    void testUnexpectedRuntimeExceptionPropagation() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            ConcurrentTransactionProcessor processor =
                    new ConcurrentTransactionProcessor(executor, 5_000L);

            assertThatThrownBy(() -> processor.execute(() -> {
                throw new IllegalArgumentException("Unexpected bad state");
            }))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Unexpected bad state");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("4. Propagates RejectedExecutionException when executor rejects submission")
    void testExecutorRejectionHandling() {
        ExecutorService rejectingExecutor = new ThreadPoolExecutor(
                1, 1, 0L, TimeUnit.MILLISECONDS,
                new java.util.concurrent.ArrayBlockingQueue<>(1),
                new ThreadPoolExecutor.AbortPolicy());
        rejectingExecutor.shutdown();

        ConcurrentTransactionProcessor processor =
                new ConcurrentTransactionProcessor(rejectingExecutor, 5_000L);

        assertThatThrownBy(() -> processor.execute(() -> "should-not-run"))
                .isInstanceOf(RejectedExecutionException.class);
    }

    @Test
    @DisplayName("5. Handles timeout by cancelling future and throwing TransactionTimeoutException")
    void testTimeoutHandling() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch taskStarted = new CountDownLatch(1);
        CountDownLatch releaseTask = new CountDownLatch(1);
        try {
            ConcurrentTransactionProcessor processor =
                    new ConcurrentTransactionProcessor(executor, 50L);

            assertThatThrownBy(() -> processor.execute(() -> {
                taskStarted.countDown();
                try {
                    releaseTask.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return "late-result";
            }))
                    .isInstanceOf(TransactionTimeoutException.class)
                    .hasMessageContaining("timed out after 50 ms")
                    .hasCauseInstanceOf(TimeoutException.class);

            assertThat(taskStarted.await(1, TimeUnit.SECONDS)).isTrue();
        } finally {
            releaseTask.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("6. Handles interrupted execution and restores caller interrupt flag")
    void testInterruptedExecutionRestoresInterruptFlag() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch taskStarted = new CountDownLatch(1);
        CountDownLatch releaseTask = new CountDownLatch(1);
        try {
            ConcurrentTransactionProcessor processor =
                    new ConcurrentTransactionProcessor(executor, 5_000L);

            Thread caller = Thread.currentThread();
            Thread interrupter = new Thread(() -> {
                try {
                    if (taskStarted.await(2, TimeUnit.SECONDS)) {
                        Thread.sleep(30L);
                        caller.interrupt();
                    }
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            });
            interrupter.start();

            try {
                assertThatThrownBy(() -> processor.execute(() -> {
                    taskStarted.countDown();
                    try {
                        releaseTask.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                    return "interrupted-result";
                }))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("interrupted");

                assertThat(Thread.currentThread().isInterrupted()).isTrue();
            } finally {
                // Clear interrupt status so JUnit/Surefire thread remains clean
                Thread.interrupted();
                interrupter.join(2_000L);
            }
        } finally {
            releaseTask.countDown();
            executor.shutdownNow();
        }
    }
}
