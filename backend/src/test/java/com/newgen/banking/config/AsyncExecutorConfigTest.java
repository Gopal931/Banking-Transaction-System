package com.newgen.banking.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AsyncExecutorConfigTest {

    @Test
    @DisplayName("Spring context creates bounded ThreadPoolExecutor transactionExecutor, names workers, rejects overflow, and shuts down")
    void testBoundedTransactionExecutorConfigurationNamingRejectionAndShutdown() throws Exception {
        ExecutorService executor;
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext(AsyncExecutorConfig.class, ExecutorConsumer.class)) {

            assertThat(context.containsBean("transactionExecutor")).isTrue();
            executor = context.getBean("transactionExecutor", ExecutorService.class);
            ExecutorConsumer consumer = context.getBean(ExecutorConsumer.class);

            assertThat(consumer.getExecutor()).isSameAs(executor);
            assertThat(executor).isInstanceOf(ThreadPoolExecutor.class);

            ThreadPoolExecutor pool = (ThreadPoolExecutor) executor;
            assertThat(pool.getCorePoolSize()).isEqualTo(4);
            assertThat(pool.getMaximumPoolSize()).isEqualTo(4);
            assertThat(pool.getKeepAliveTime(TimeUnit.SECONDS)).isZero();
            assertThat(pool.getQueue()).isInstanceOf(ArrayBlockingQueue.class);
            assertThat(pool.getQueue().remainingCapacity() + pool.getQueue().size()).isEqualTo(100);
            assertThat(pool.getRejectedExecutionHandler()).isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
            assertThat(executor.isShutdown()).isFalse();

            // Verify worker thread naming
            List<Callable<String>> namingTasks = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                namingTasks.add(() -> Thread.currentThread().getName());
            }
            List<Future<String>> namingFutures = executor.invokeAll(namingTasks);
            List<String> threadNames = new ArrayList<>();
            for (Future<String> future : namingFutures) {
                threadNames.add(future.get(5, TimeUnit.SECONDS));
            }
            assertThat(threadNames).hasSize(4);
            assertThat(threadNames).allMatch(name -> name.startsWith("transaction-worker-"));

            // Verify AbortPolicy rejects when all 4 workers are busy and 100-capacity queue is full
            CountDownLatch workersStarted = new CountDownLatch(4);
            CountDownLatch releaseWorkers = new CountDownLatch(1);
            List<Future<?>> saturatedFutures = new ArrayList<>();
            try {
                for (int i = 0; i < 4; i++) {
                    saturatedFutures.add(executor.submit(() -> {
                        workersStarted.countDown();
                        try {
                            releaseWorkers.await(10, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }));
                }
                assertThat(workersStarted.await(5, TimeUnit.SECONDS)).isTrue();

                for (int i = 0; i < 100; i++) {
                    saturatedFutures.add(executor.submit(() -> {}));
                }

                assertThatThrownBy(() -> executor.submit(() -> {}))
                        .isInstanceOf(RejectedExecutionException.class);
            } finally {
                releaseWorkers.countDown();
                for (Future<?> f : saturatedFutures) {
                    f.get(10, TimeUnit.SECONDS);
                }
            }
        }

        assertThat(executor.isShutdown()).isTrue();
        assertThat(executor.isTerminated()).isTrue();
    }

    @Component
    static class ExecutorConsumer {
        private final ExecutorService executor;

        ExecutorConsumer(@Qualifier("transactionExecutor") ExecutorService executor) {
            this.executor = executor;
        }

        ExecutorService getExecutor() {
            return executor;
        }
    }
}
