package com.newgen.banking.service;

import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.TransactionTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Non-transactional orchestrator providing idempotent execution around TransactionService.
 * When a concurrent duplicate Idempotency-Key loses the PostgreSQL unique-constraint race,
 * TransactionService's transaction rolls back completely and this service loads the committed
 * transaction in a fresh read-only transaction to replay or return 409 Conflict.
 */
@Service
public class IdempotentTransactionService {

    private static final Logger log = LoggerFactory.getLogger(IdempotentTransactionService.class);
    private static final int MAX_KEY_LENGTH = 128;

    private final TransactionService transactionService;
    private final ConcurrentTransactionProcessor concurrentTransactionProcessor;
    private final FailedTransactionService failedTransactionService;

    public IdempotentTransactionService(
            TransactionService transactionService,
            ConcurrentTransactionProcessor concurrentTransactionProcessor,
            FailedTransactionService failedTransactionService) {
        this.transactionService = transactionService;
        this.concurrentTransactionProcessor = concurrentTransactionProcessor;
        this.failedTransactionService = failedTransactionService;
    }

    public IdempotentOutcome deposit(DepositRequest request, String idempotencyKey) {
        ExpectedPayload expected = new ExpectedPayload(
                "DEPOSIT",
                null,
                request.getAccountId(),
                request.getAmount(),
                normalizeDescription(request.getDescription(), "Account Deposit")
        );
        return executeIdempotent(idempotencyKey, expected,
                () -> transactionService.deposit(request, normalizeKey(idempotencyKey)));
    }

    public IdempotentOutcome withdraw(WithdrawRequest request, String idempotencyKey) {
        ExpectedPayload expected = new ExpectedPayload(
                "WITHDRAWAL",
                request.getAccountId(),
                null,
                request.getAmount(),
                normalizeDescription(request.getDescription(), "Account Withdrawal")
        );
        return executeIdempotent(idempotencyKey, expected,
                () -> transactionService.withdraw(request, normalizeKey(idempotencyKey)));
    }

    public IdempotentOutcome transfer(TransferRequest request, String idempotencyKey) {
        ExpectedPayload expected = new ExpectedPayload(
                "TRANSFER",
                request.getSourceAccountId(),
                request.getTargetAccountId(),
                request.getAmount(),
                normalizeDescription(request.getDescription(), "Account Transfer")
        );
        return executeIdempotent(idempotencyKey, expected,
                () -> transactionService.transfer(request, normalizeKey(idempotencyKey)));
    }

    private IdempotentOutcome executeIdempotent(
            String rawKey, ExpectedPayload expected, Supplier<TransactionResponse> operation) {

        long startNanos = System.nanoTime();
        Map<String, String> previousContext = MDC.getCopyOfContextMap();
        populateTransactionMdc(expected);

        try {
            if (rawKey == null) {
                try {
                    TransactionResponse created = concurrentTransactionProcessor.execute(operation);
                    logSuccess(expected, created, elapsedMillis(startNanos));
                    return new IdempotentOutcome(created, false);
                } catch (TransactionTimeoutException ex) {
                    logTimeout(expected, elapsedMillis(startNanos));
                    throw ex;
                } catch (RuntimeException ex) {
                    recordFailureSafely(expected, ex);
                    logFailure(expected, ex, elapsedMillis(startNanos));
                    throw ex;
                }
            }

            final String key;
            try {
                key = validateAndNormalizeKey(rawKey);
            } catch (InvalidRequestException ex) {
                logFailure(expected, ex, elapsedMillis(startNanos));
                throw ex;
            }

            Optional<TransactionResponse> existing = transactionService.findByIdempotencyKey(key);
            if (existing.isPresent()) {
                return resolveReplay(existing.get(), expected, elapsedMillis(startNanos));
            }

            try {
                TransactionResponse created = concurrentTransactionProcessor.execute(operation);
                logSuccess(expected, created, elapsedMillis(startNanos));
                return new IdempotentOutcome(created, false);
            } catch (DataIntegrityViolationException ex) {
                Optional<TransactionResponse> raced = transactionService.findByIdempotencyKey(key);
                if (raced.isPresent()) {
                    return resolveReplay(raced.get(), expected, elapsedMillis(startNanos));
                }
                recordFailureSafely(expected, ex);
                logFailure(expected, ex, elapsedMillis(startNanos));
                throw ex;
            } catch (TransactionTimeoutException ex) {
                logTimeout(expected, elapsedMillis(startNanos));
                throw ex;
            } catch (RuntimeException ex) {
                recordFailureSafely(expected, ex);
                logFailure(expected, ex, elapsedMillis(startNanos));
                throw ex;
            }
        } finally {
            restoreMdc(previousContext);
        }
    }

    private IdempotentOutcome resolveReplay(
            TransactionResponse existing, ExpectedPayload expected, long durationMs) {
        MDC.put("txRef", existing.getTransactionReference());
        MDC.put("durationMs", String.valueOf(durationMs));
        if (!matchesPayload(existing, expected)) {
            MDC.put("result", "CONFLICT");
            MDC.put("errorCategory", "ACCOUNT_CONFLICT");
            log.warn("Idempotency conflict operation={} existingTxRef={} result=CONFLICT errorCategory=ACCOUNT_CONFLICT durationMs={}",
                    expected.transactionType(), existing.getTransactionReference(), durationMs);
            throw new ConflictException("Idempotency-Key has already been used with a different transaction payload");
        }
        MDC.put("result", "REPLAYED");
        log.info("Idempotent transaction replayed operation={} txRef={} result=REPLAYED durationMs={}",
                existing.getTransactionType(), existing.getTransactionReference(), durationMs);
        return new IdempotentOutcome(existing, true);
    }

    private void logSuccess(ExpectedPayload expected, TransactionResponse created, long durationMs) {
        MDC.put("txRef", created.getTransactionReference());
        MDC.put("result", "SUCCESS");
        MDC.put("durationMs", String.valueOf(durationMs));
        log.info("Transaction completed operation={} txRef={} result=SUCCESS durationMs={}",
                expected.transactionType(), created.getTransactionReference(), durationMs);
    }

    private void logTimeout(ExpectedPayload expected, long durationMs) {
        MDC.put("result", "TIMEOUT_UNCERTAIN");
        MDC.put("errorCategory", "TIMEOUT");
        MDC.put("durationMs", String.valueOf(durationMs));
        log.warn("Transaction execution timed out operation={} result=TIMEOUT_UNCERTAIN errorCategory=TIMEOUT durationMs={}",
                expected.transactionType(), durationMs);
    }

    private void logFailure(ExpectedPayload expected, Throwable failure, long durationMs) {
        String errorCategory = FailedTransactionService.classifyErrorCategory(failure);
        MDC.put("result", "FAILED");
        MDC.put("errorCategory", errorCategory);
        MDC.put("durationMs", String.valueOf(durationMs));
        if ("INTERNAL_ERROR".equals(errorCategory)) {
            log.error("Transaction failed operation={} result=FAILED errorCategory={} durationMs={}",
                    expected.transactionType(), errorCategory, durationMs);
        } else {
            log.warn("Transaction failed operation={} result=FAILED errorCategory={} durationMs={}",
                    expected.transactionType(), errorCategory, durationMs);
        }
    }

    private void populateTransactionMdc(ExpectedPayload expected) {
        MDC.put("operation", expected.transactionType());
        if ("DEPOSIT".equals(expected.transactionType()) && expected.targetAccountId() != null) {
            MDC.put("accountId", String.valueOf(expected.targetAccountId()));
        } else if ("WITHDRAWAL".equals(expected.transactionType()) && expected.sourceAccountId() != null) {
            MDC.put("accountId", String.valueOf(expected.sourceAccountId()));
        } else {
            if (expected.sourceAccountId() != null) {
                MDC.put("sourceAccountId", String.valueOf(expected.sourceAccountId()));
            }
            if (expected.targetAccountId() != null) {
                MDC.put("targetAccountId", String.valueOf(expected.targetAccountId()));
            }
        }
    }

    private void restoreMdc(Map<String, String> previousContext) {
        if (previousContext != null) {
            MDC.setContextMap(previousContext);
        } else {
            MDC.clear();
        }
    }

    private long elapsedMillis(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }

    private void recordFailureSafely(ExpectedPayload expected, Throwable failure) {
        try {
            failedTransactionService.recordFailure(
                    expected.transactionType(),
                    expected.sourceAccountId(),
                    expected.targetAccountId(),
                    expected.amount(),
                    failure);
        } catch (RuntimeException ex) {
            log.warn("Failed to record failed_transaction entry for {}", expected.transactionType());
        }
    }

    private boolean matchesPayload(TransactionResponse existing, ExpectedPayload expected) {
        if (!Objects.equals(existing.getTransactionType(), expected.transactionType())) {
            return false;
        }
        if (!Objects.equals(existing.getSourceAccountId(), expected.sourceAccountId())) {
            return false;
        }
        if (!Objects.equals(existing.getTargetAccountId(), expected.targetAccountId())) {
            return false;
        }
        if (existing.getAmount() == null || expected.amount() == null
                || existing.getAmount().compareTo(expected.amount()) != 0) {
            return false;
        }
        return Objects.equals(existing.getDescription(), expected.description());
    }

    private String validateAndNormalizeKey(String rawKey) {
        if (rawKey.isBlank() || rawKey.length() > MAX_KEY_LENGTH) {
            throw new InvalidRequestException(
                    "Idempotency-Key must not be blank and must not exceed " + MAX_KEY_LENGTH + " characters");
        }
        return rawKey.trim();
    }

    private String normalizeKey(String rawKey) {
        return rawKey == null ? null : rawKey.trim();
    }

    private String normalizeDescription(String description, String defaultText) {
        return (description != null && !description.isBlank()) ? description.trim() : defaultText;
    }

    public record IdempotentOutcome(TransactionResponse response, boolean replayed) {
    }

    private record ExpectedPayload(
            String transactionType,
            Long sourceAccountId,
            Long targetAccountId,
            BigDecimal amount,
            String description) {
    }
}
