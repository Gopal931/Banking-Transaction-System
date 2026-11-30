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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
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

        if (rawKey == null) {
            try {
                return new IdempotentOutcome(concurrentTransactionProcessor.execute(operation), false);
            } catch (TransactionTimeoutException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                recordFailureSafely(expected, ex);
                throw ex;
            }
        }

        String key = validateAndNormalizeKey(rawKey);

        Optional<TransactionResponse> existing = transactionService.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return resolveReplay(existing.get(), expected);
        }

        try {
            TransactionResponse created = concurrentTransactionProcessor.execute(operation);
            log.info("Processed idempotent {} transaction reference={}",
                    expected.transactionType(), created.getTransactionReference());
            return new IdempotentOutcome(created, false);
        } catch (DataIntegrityViolationException ex) {
            Optional<TransactionResponse> raced = transactionService.findByIdempotencyKey(key);
            if (raced.isPresent()) {
                return resolveReplay(raced.get(), expected);
            }
            recordFailureSafely(expected, ex);
            throw ex;
        } catch (TransactionTimeoutException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            recordFailureSafely(expected, ex);
            throw ex;
        }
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

    private IdempotentOutcome resolveReplay(TransactionResponse existing, ExpectedPayload expected) {
        if (!matchesPayload(existing, expected)) {
            log.warn("Idempotency conflict on {} against existing reference={}",
                    expected.transactionType(), existing.getTransactionReference());
            throw new ConflictException("Idempotency-Key has already been used with a different transaction payload");
        }
        log.info("Replaying idempotent {} transaction reference={}",
                existing.getTransactionType(), existing.getTransactionReference());
        return new IdempotentOutcome(existing, true);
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
