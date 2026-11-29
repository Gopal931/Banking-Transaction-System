package com.newgen.banking.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.newgen.banking.dto.BatchItemStatus;
import com.newgen.banking.dto.BatchTransactionItemRequest;
import com.newgen.banking.dto.BatchTransactionRequest;
import com.newgen.banking.dto.BatchTransactionResponse;
import com.newgen.banking.dto.BatchTransactionType;
import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.ResourceNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BatchTransactionServiceTest {

    @Mock
    private TransactionService transactionService;

    private ExecutorService executor;
    private BatchTransactionService batchTransactionService;

    @BeforeEach
    void setUp() {
        executor = new ThreadPoolExecutor(
                4, 4, 0L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(100), new ThreadPoolExecutor.AbortPolicy());
        batchTransactionService = new BatchTransactionService(transactionService, executor);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    @DisplayName("Deposit batch executes all items concurrently and preserves order")
    void testDepositBatchExecution() {
        when(transactionService.deposit(any(DepositRequest.class)))
                .thenAnswer(inv -> {
                    DepositRequest req = inv.getArgument(0);
                    return txResponse("TXN-DEP-" + req.getAccountId(), "DEPOSIT", req.getAmount());
                });

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("100.00"), "Dep 1"),
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 2L, null, new BigDecimal("200.00"), "Dep 2")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatch(request);

        assertThat(response.getTotalItems()).isEqualTo(2);
        assertThat(response.getSuccessCount()).isEqualTo(2);
        assertThat(response.getFailedCount()).isZero();
        assertThat(response.getResults()).hasSize(2);
        assertThat(response.getResults().get(0).getItemIndex()).isZero();
        assertThat(response.getResults().get(0).getTransactionReference()).isEqualTo("TXN-DEP-1");
        assertThat(response.getResults().get(1).getItemIndex()).isEqualTo(1);
        assertThat(response.getResults().get(1).getTransactionReference()).isEqualTo("TXN-DEP-2");
    }

    @Test
    @DisplayName("Withdrawal batch executes all items concurrently")
    void testWithdrawalBatchExecution() {
        when(transactionService.withdraw(any(WithdrawRequest.class)))
                .thenAnswer(inv -> {
                    WithdrawRequest req = inv.getArgument(0);
                    return txResponse("TXN-WD-" + req.getAccountId(), "WITHDRAWAL", req.getAmount());
                });

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, 1L, null, new BigDecimal("50.00"), "WD 1"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, 2L, null, new BigDecimal("75.00"), "WD 2")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatch(request);

        assertThat(response.getTotalItems()).isEqualTo(2);
        assertThat(response.getSuccessCount()).isEqualTo(2);
        assertThat(response.getFailedCount()).isZero();
        assertThat(response.getResults()).allMatch(r -> r.getStatus() == BatchItemStatus.SUCCESS);
    }

    @Test
    @DisplayName("Transfer batch executes all items concurrently")
    void testTransferBatchExecution() {
        when(transactionService.transfer(any(TransferRequest.class)))
                .thenAnswer(inv -> {
                    TransferRequest req = inv.getArgument(0);
                    return txResponse("TXN-TRF-" + req.getSourceAccountId() + "-" + req.getTargetAccountId(),
                            "TRANSFER", req.getAmount());
                });

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, 1L, 2L, new BigDecimal("120.00"), "T1"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, 3L, 4L, new BigDecimal("80.00"), "T2")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatch(request);

        assertThat(response.getTotalItems()).isEqualTo(2);
        assertThat(response.getSuccessCount()).isEqualTo(2);
        assertThat(response.getFailedCount()).isZero();
        assertThat(response.getResults().get(0).getTransactionReference()).isEqualTo("TXN-TRF-1-2");
        assertThat(response.getResults().get(1).getTransactionReference()).isEqualTo("TXN-TRF-3-4");
    }

    @Test
    @DisplayName("Mixed batch with partial domain failure isolates failure and preserves item order")
    void testMixedBatchAndPartialFailures() {
        when(transactionService.deposit(any(DepositRequest.class)))
                .thenReturn(txResponse("TXN-DEP-1", "DEPOSIT", new BigDecimal("100.00")));
        when(transactionService.withdraw(any(WithdrawRequest.class)))
                .thenThrow(new InsufficientFundsException("Insufficient funds in account ACCT-1"));
        when(transactionService.transfer(any(TransferRequest.class)))
                .thenReturn(txResponse("TXN-TRF-1-2", "TRANSFER", new BigDecimal("50.00")));

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("100.00"), "Dep"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, 1L, null, new BigDecimal("9999.00"), "WD"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, 1L, 2L, new BigDecimal("50.00"), "Trf")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatch(request);

        assertThat(response.getTotalItems()).isEqualTo(3);
        assertThat(response.getSuccessCount()).isEqualTo(2);
        assertThat(response.getFailedCount()).isEqualTo(1);
        assertThat(response.getSuccessCount() + response.getFailedCount()).isEqualTo(response.getTotalItems());

        assertThat(response.getResults().get(0).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);
        assertThat(response.getResults().get(0).getItemIndex()).isZero();

        assertThat(response.getResults().get(1).getStatus()).isEqualTo(BatchItemStatus.FAILED);
        assertThat(response.getResults().get(1).getItemIndex()).isEqualTo(1);
        assertThat(response.getResults().get(1).getErrorCode()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(response.getResults().get(1).getErrorMessage()).contains("Insufficient funds");

        assertThat(response.getResults().get(2).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);
        assertThat(response.getResults().get(2).getItemIndex()).isEqualTo(2);
    }

    @Test
    @DisplayName("Unexpected RuntimeException returns safe INTERNAL_ERROR and does not leak sensitive message or stack trace in logs")
    void testUnexpectedExceptionReturnsSafeMessage() {
        Logger serviceLogger = (Logger) LoggerFactory.getLogger(BatchTransactionService.class);
        ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
        listAppender.start();
        serviceLogger.addAppender(listAppender);

        try {
            when(transactionService.deposit(any(DepositRequest.class)))
                    .thenThrow(new RuntimeException("JDBC connection password=secret failed at com.internal.Db"));

            BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                    new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("10.00"), "Dep")
            ));

            BatchTransactionResponse response = batchTransactionService.processBatch(request);

            assertThat(response.getTotalItems()).isEqualTo(1);
            assertThat(response.getSuccessCount()).isZero();
            assertThat(response.getFailedCount()).isEqualTo(1);
            assertThat(response.getResults().get(0).getErrorCode()).isEqualTo("INTERNAL_ERROR");
            assertThat(response.getResults().get(0).getErrorMessage())
                    .doesNotContain("secret")
                    .doesNotContain("JDBC")
                    .isEqualTo("Transaction failed due to an unexpected internal error");

            assertThat(listAppender.list).isNotEmpty();
            assertThat(listAppender.list).allSatisfy(event -> {
                assertThat(event.getFormattedMessage())
                        .doesNotContain("password=secret")
                        .doesNotContain("JDBC")
                        .contains("errorCategory=INTERNAL_ERROR")
                        .contains("exceptionType=RuntimeException");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            serviceLogger.detachAppender(listAppender);
            listAppender.stop();
        }
    }

    @Test
    @DisplayName("Executor rejection returns EXECUTOR_REJECTED without crashing batch")
    void testExecutorRejectionHandledPerItem() {
        ExecutorService rejectingExecutor = mock(ExecutorService.class);
        doThrow(new RejectedExecutionException("Queue full"))
                .when(rejectingExecutor)
                .submit(any(Callable.class));

        BatchTransactionService serviceWithRejectingPool =
                new BatchTransactionService(transactionService, rejectingExecutor);

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("10.00"), "Dep")
        ));

        BatchTransactionResponse response = serviceWithRejectingPool.processBatch(request);

        assertThat(response.getTotalItems()).isEqualTo(1);
        assertThat(response.getSuccessCount()).isZero();
        assertThat(response.getFailedCount()).isEqualTo(1);
        assertThat(response.getResults().get(0).getStatus()).isEqualTo(BatchItemStatus.FAILED);
        assertThat(response.getResults().get(0).getErrorCode()).isEqualTo("EXECUTOR_REJECTED");
    }

    @Test
    @DisplayName("CompletableFuture orchestration executes mixed batch, handles exceptions, and preserves order")
    void testCompletableFutureOrchestration() {
        when(transactionService.deposit(any(DepositRequest.class)))
                .thenReturn(txResponse("TXN-CF-1", "DEPOSIT", new BigDecimal("300.00")));
        when(transactionService.withdraw(any(WithdrawRequest.class)))
                .thenThrow(new ResourceNotFoundException("Account not found with id: 999"));

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("300.00"), "CF Dep"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, 999L, null, new BigDecimal("10.00"), "CF WD")
        ));

        BatchTransactionResponse response = batchTransactionService.processBatchAsync(request);

        assertThat(response.getTotalItems()).isEqualTo(2);
        assertThat(response.getSuccessCount()).isEqualTo(1);
        assertThat(response.getFailedCount()).isEqualTo(1);
        assertThat(response.getResults().get(0).getItemIndex()).isZero();
        assertThat(response.getResults().get(0).getStatus()).isEqualTo(BatchItemStatus.SUCCESS);
        assertThat(response.getResults().get(0).getTransactionReference()).isEqualTo("TXN-CF-1");
        assertThat(response.getResults().get(1).getItemIndex()).isEqualTo(1);
        assertThat(response.getResults().get(1).getStatus()).isEqualTo(BatchItemStatus.FAILED);
        assertThat(response.getResults().get(1).getErrorCode()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    @DisplayName("CompletableFuture executor rejection returns EXECUTOR_REJECTED per item without false success")
    void testCompletableFutureExecutorRejectionHandledPerItem() {
        ExecutorService rejectingExecutor = mock(ExecutorService.class);
        doThrow(new RejectedExecutionException("Queue full"))
                .when(rejectingExecutor)
                .execute(any(Runnable.class));

        BatchTransactionService serviceWithRejectingPool =
                new BatchTransactionService(transactionService, rejectingExecutor);

        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("25.00"), "CF Reject")
        ));

        BatchTransactionResponse response = serviceWithRejectingPool.processBatchAsync(request);

        assertThat(response.getTotalItems()).isEqualTo(1);
        assertThat(response.getSuccessCount()).isZero();
        assertThat(response.getFailedCount()).isEqualTo(1);
        assertThat(response.getResults()).hasSize(1);
        assertThat(response.getResults().get(0).getItemIndex()).isZero();
        assertThat(response.getResults().get(0).getStatus()).isEqualTo(BatchItemStatus.FAILED);
        assertThat(response.getResults().get(0).getErrorCode()).isEqualTo("EXECUTOR_REJECTED");
        assertThat(response.getResults().get(0).getTransactionReference()).isNull();
        assertThat(response.getResults().get(0).getTransaction()).isNull();
    }

    private TransactionResponse txResponse(String ref, String type, BigDecimal amount) {
        return new TransactionResponse(
                1L, ref, 1L, 2L, type, amount, "USD", "SUCCESS", "test", new BigDecimal("1000.00"), OffsetDateTime.now());
    }
}
