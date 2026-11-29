package com.newgen.banking.service;

import com.newgen.banking.dto.BatchItemStatus;
import com.newgen.banking.dto.BatchTransactionItemRequest;
import com.newgen.banking.dto.BatchTransactionItemResponse;
import com.newgen.banking.dto.BatchTransactionRequest;
import com.newgen.banking.dto.BatchTransactionResponse;
import com.newgen.banking.dto.BatchTransactionType;
import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Processes batches of DEPOSIT, WITHDRAWAL, and TRANSFER requests concurrently
 * using the Spring-managed transactionExecutor while delegating each item to
 * TransactionService so every item runs in its own independent @Transactional boundary.
 */
@Service
public class BatchTransactionService {

    private static final Logger log = LoggerFactory.getLogger(BatchTransactionService.class);
    private static final long BATCH_TIMEOUT_SECONDS = 60L;

    private final TransactionService transactionService;
    private final ExecutorService transactionExecutor;

    public BatchTransactionService(
            TransactionService transactionService,
            @Qualifier("transactionExecutor") ExecutorService transactionExecutor) {
        this.transactionService = transactionService;
        this.transactionExecutor = transactionExecutor;
    }

    /**
     * Executes all batch items concurrently using Callable and Future.
     */
    public BatchTransactionResponse processBatch(BatchTransactionRequest request) {
        List<BatchTransactionItemRequest> items = validateRequestItems(request);
        int totalItems = items.size();

        ConcurrentHashMap<Integer, BatchTransactionItemResponse> resultMap = new ConcurrentHashMap<>();
        List<Future<BatchTransactionItemResponse>> futures = new ArrayList<>(totalItems);

        for (int i = 0; i < totalItems; i++) {
            final int index = i;
            final BatchTransactionItemRequest item = items.get(i);
            Callable<BatchTransactionItemResponse> task = () -> executeItem(index, item);
            try {
                futures.add(transactionExecutor.submit(task));
            } catch (RejectedExecutionException ex) {
                log.warn("Batch item {} rejected by transactionExecutor", index);
                resultMap.put(index, executorRejectedResponse(index, item));
                futures.add(null);
            }
        }

        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(BATCH_TIMEOUT_SECONDS);
        boolean timedOut = false;
        boolean interrupted = false;

        for (int i = 0; i < totalItems; i++) {
            Future<BatchTransactionItemResponse> future = futures.get(i);
            if (future == null) {
                continue;
            }
            BatchTransactionItemRequest item = items.get(i);
            if (timedOut) {
                resultMap.putIfAbsent(i, timeoutResponse(i, item));
                continue;
            }
            if (interrupted) {
                resultMap.putIfAbsent(i, interruptedResponse(i, item));
                continue;
            }

            long remainingNanos = Math.max(1L, deadlineNanos - System.nanoTime());
            try {
                BatchTransactionItemResponse itemResult = future.get(remainingNanos, TimeUnit.NANOSECONDS);
                resultMap.put(i, itemResult);
            } catch (TimeoutException ex) {
                timedOut = true;
                log.warn("Batch execution timed out waiting for item {}", i);
                resultMap.putIfAbsent(i, timeoutResponse(i, item));
            } catch (InterruptedException ex) {
                interrupted = true;
                Thread.currentThread().interrupt();
                log.warn("Batch execution interrupted waiting for item {}", i);
                resultMap.putIfAbsent(i, interruptedResponse(i, item));
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                log.error("Unexpected execution failure on batch item {} ({}, errorCategory=EXECUTION_ERROR, exceptionType={})",
                        i, item != null ? item.getTransactionType() : null, safeExceptionType(cause));
                resultMap.putIfAbsent(i, internalErrorResponse(i, item));
            }
        }

        return buildBatchResponse(items, resultMap);
    }

    /**
     * Executes all batch items concurrently using CompletableFuture.supplyAsync
     * on the explicitly injected transactionExecutor and CompletableFuture.allOf.
     */
    public BatchTransactionResponse processBatchAsync(BatchTransactionRequest request) {
        List<BatchTransactionItemRequest> items = validateRequestItems(request);
        int totalItems = items.size();

        ConcurrentHashMap<Integer, BatchTransactionItemResponse> resultMap = new ConcurrentHashMap<>();
        List<CompletableFuture<Void>> stageFutures = new ArrayList<>(totalItems);

        for (int i = 0; i < totalItems; i++) {
            final int index = i;
            final BatchTransactionItemRequest item = items.get(i);
            try {
                CompletableFuture<Void> stage = CompletableFuture
                        .supplyAsync(() -> executeItem(index, item), transactionExecutor)
                        .handle((res, ex) -> {
                            if (ex != null) {
                                Throwable cause = (ex instanceof CompletionException && ex.getCause() != null)
                                        ? ex.getCause() : ex;
                                log.error("Unexpected async failure on batch item {} ({}, errorCategory=EXECUTION_ERROR, exceptionType={})",
                                        index, item != null ? item.getTransactionType() : null, safeExceptionType(cause));
                                resultMap.put(index, internalErrorResponse(index, item));
                            } else {
                                resultMap.put(index, res);
                            }
                            return null;
                        });
                stageFutures.add(stage);
            } catch (RejectedExecutionException ex) {
                log.warn("Async batch item {} rejected by transactionExecutor", index);
                resultMap.put(index, executorRejectedResponse(index, item));
            }
        }

        if (!stageFutures.isEmpty()) {
            CompletableFuture<Void> allDone = CompletableFuture.allOf(
                    stageFutures.toArray(new CompletableFuture[0]));
            try {
                allDone.get(BATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (TimeoutException ex) {
                log.warn("Async batch execution timed out after {} seconds", BATCH_TIMEOUT_SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                log.warn("Async batch execution interrupted while waiting for completion");
                for (int i = 0; i < totalItems; i++) {
                    resultMap.putIfAbsent(i, interruptedResponse(i, items.get(i)));
                }
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                log.error("Unexpected error awaiting async batch completion (errorCategory=EXECUTION_ERROR, exceptionType={})",
                        safeExceptionType(cause));
            }
        }

        for (int i = 0; i < totalItems; i++) {
            resultMap.putIfAbsent(i, timeoutResponse(i, items.get(i)));
        }

        return buildBatchResponse(items, resultMap);
    }

    private List<BatchTransactionItemRequest> validateRequestItems(BatchTransactionRequest request) {
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new InvalidRequestException("Batch request must contain at least one transaction item");
        }
        return request.getItems();
    }

    private BatchTransactionItemResponse executeItem(int index, BatchTransactionItemRequest item) {
        if (item == null || item.getTransactionType() == null) {
            return BatchTransactionItemResponse.failure(
                    index,
                    item != null ? item.getTransactionType() : null,
                    "INVALID_REQUEST",
                    "Batch item and transaction type are required");
        }

        BatchTransactionType type = item.getTransactionType();
        try {
            TransactionResponse txResponse = switch (type) {
                case DEPOSIT -> transactionService.deposit(
                        new DepositRequest(item.getSourceAccountId(), item.getAmount(), item.getDescription()));
                case WITHDRAWAL -> transactionService.withdraw(
                        new WithdrawRequest(item.getSourceAccountId(), item.getAmount(), item.getDescription()));
                case TRANSFER -> transactionService.transfer(
                        new TransferRequest(item.getSourceAccountId(), item.getTargetAccountId(),
                                item.getAmount(), item.getDescription()));
            };
            return BatchTransactionItemResponse.success(index, type, txResponse);
        } catch (ResourceNotFoundException ex) {
            return BatchTransactionItemResponse.failure(index, type, "RESOURCE_NOT_FOUND", ex.getMessage());
        } catch (InsufficientFundsException ex) {
            return BatchTransactionItemResponse.failure(index, type, "INSUFFICIENT_FUNDS", ex.getMessage());
        } catch (ConflictException ex) {
            return BatchTransactionItemResponse.failure(index, type, "CONFLICT", ex.getMessage());
        } catch (InvalidRequestException ex) {
            return BatchTransactionItemResponse.failure(index, type, "INVALID_REQUEST", ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("Unexpected runtime error processing batch item {} ({}, errorCategory=INTERNAL_ERROR, exceptionType={})",
                    index, type, safeExceptionType(ex));
            return internalErrorResponse(index, item);
        }
    }

    private BatchTransactionResponse buildBatchResponse(
            List<BatchTransactionItemRequest> items,
            ConcurrentHashMap<Integer, BatchTransactionItemResponse> resultMap) {

        int totalItems = items.size();
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failedCount = new AtomicInteger(0);
        List<BatchTransactionItemResponse> orderedResults = new ArrayList<>(totalItems);

        for (int i = 0; i < totalItems; i++) {
            BatchTransactionItemResponse res = resultMap.getOrDefault(i, internalErrorResponse(i, items.get(i)));
            if (res.getStatus() == BatchItemStatus.SUCCESS) {
                successCount.incrementAndGet();
            } else {
                failedCount.incrementAndGet();
            }
            orderedResults.add(res);
        }

        return new BatchTransactionResponse(totalItems, successCount.get(), failedCount.get(), orderedResults);
    }

    private BatchTransactionItemResponse executorRejectedResponse(int index, BatchTransactionItemRequest item) {
        return BatchTransactionItemResponse.failure(
                index,
                item != null ? item.getTransactionType() : null,
                "EXECUTOR_REJECTED",
                "Transaction could not be queued because the worker pool is at capacity");
    }

    private BatchTransactionItemResponse timeoutResponse(int index, BatchTransactionItemRequest item) {
        return BatchTransactionItemResponse.failure(
                index,
                item != null ? item.getTransactionType() : null,
                "EXECUTION_TIMEOUT",
                "Batch execution timed out while awaiting transaction completion; transaction outcome is unknown");
    }

    private BatchTransactionItemResponse interruptedResponse(int index, BatchTransactionItemRequest item) {
        return BatchTransactionItemResponse.failure(
                index,
                item != null ? item.getTransactionType() : null,
                "EXECUTION_INTERRUPTED",
                "Batch execution was interrupted while awaiting transaction completion; transaction outcome is unknown");
    }

    private BatchTransactionItemResponse internalErrorResponse(int index, BatchTransactionItemRequest item) {
        return BatchTransactionItemResponse.failure(
                index,
                item != null ? item.getTransactionType() : null,
                "INTERNAL_ERROR",
                "Transaction failed due to an unexpected internal error");
    }

    private String safeExceptionType(Throwable ex) {
        return ex != null ? ex.getClass().getSimpleName() : "Unknown";
    }
}
