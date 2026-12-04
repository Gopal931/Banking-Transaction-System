package com.newgen.banking.service;

import com.newgen.banking.dto.FailedTransactionResponse;
import com.newgen.banking.dto.PagedResponse;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.FailedTransaction;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.FailedTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;

 //Records eligible failed transaction attempts in an independent REQUIRES_NEW transaction
 // so failure records survive the rollback of the primary banking transaction.

@Service
public class FailedTransactionService {

    private static final Logger log = LoggerFactory.getLogger(FailedTransactionService.class);
    private static final int MAX_PAGE_SIZE = 100;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Set<String> VALID_TRANSACTION_TYPES = Set.of("DEPOSIT", "WITHDRAWAL", "TRANSFER");

    private final FailedTransactionRepository failedTransactionRepository;
    private final AccountRepository accountRepository;

    public FailedTransactionService(
            FailedTransactionRepository failedTransactionRepository,
            AccountRepository accountRepository) {
        this.failedTransactionRepository = failedTransactionRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(
            String transactionType,
            Long sourceAccountId,
            Long targetAccountId,
            BigDecimal amount,
            Throwable failure) {
        if (transactionType == null || !VALID_TRANSACTION_TYPES.contains(transactionType)) {
            log.debug("Skipping failed_transaction record for unsupported transactionType");
            return;
        }
        if (amount == null) {
            log.debug("Skipping failed_transaction record because amount is null");
            return;
        }
        BigDecimal scaledAmount = amount.setScale(2, RoundingMode.HALF_UP);
        if (scaledAmount.compareTo(BigDecimal.ZERO) <= 0) {
            log.debug("Skipping failed_transaction record because amount is non-positive");
            return;
        }

        try {
            Account sourceAccount = resolveAccountSafely(sourceAccountId);
            Account targetAccount = resolveAccountSafely(targetAccountId);
            SanitizedError sanitizedError = sanitizeError(failure);

            FailedTransaction failed = new FailedTransaction();
            failed.setTransactionReference(generateFailureReference());
            failed.setSourceAccount(sourceAccount);
            failed.setTargetAccount(targetAccount);
            failed.setTransactionType(transactionType);
            failed.setAmount(scaledAmount);
            failed.setErrorCode(sanitizedError.code());
            failed.setErrorMessage(sanitizedError.message());
            failed.setFailedAt(OffsetDateTime.now());

            failedTransactionRepository.save(failed);
            log.debug("Recorded failed_transaction failureRef={} operation={} errorCategory={}",
                    failed.getTransactionReference(), transactionType, sanitizedError.code());
        } catch (RuntimeException ex) {
            log.warn("Unable to persist failed_transaction record for type={}", transactionType);
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<FailedTransactionResponse> searchFailedTransactions(
            String search,
            String transactionType,
            String errorCode,
            int page,
            int size) {
        Pageable pageable = createPageRequest(page, size);
        String normalizedSearch = normalizeFilter(search, false);
        String normalizedType = normalizeTransactionType(transactionType);
        String normalizedErrorCode = normalizeFilter(errorCode, true);

        Page<FailedTransactionResponse> result = failedTransactionRepository
                .searchFailedTransactions(normalizedSearch, normalizedType, normalizedErrorCode, pageable)
                .map(FailedTransactionResponse::fromEntity);
        return PagedResponse.fromPage(result);
    }

    @Transactional(readOnly = true)
    public PagedResponse<FailedTransactionResponse> getCustomerFailedTransactions(
            Long customerId,
            String transactionType,
            int page,
            int size) {
        if (customerId == null) {
            throw new InvalidRequestException("Customer ID is required");
        }
        Pageable pageable = createPageRequest(page, size);
        String normalizedType = normalizeTransactionType(transactionType);

        Page<FailedTransactionResponse> result = failedTransactionRepository
                .findByCustomerId(customerId, normalizedType, pageable)
                .map(FailedTransactionResponse::fromEntity);
        return PagedResponse.fromPage(result);
    }

    private Pageable createPageRequest(int page, int size) {
        if (page < 0) {
            throw new InvalidRequestException("Page number must be zero or positive");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        return PageRequest.of(page, size, Sort.by(Sort.Order.desc("failedAt"), Sort.Order.desc("id")));
    }

    private String normalizeTransactionType(String transactionType) {
        String normalized = normalizeFilter(transactionType, true);
        if (normalized != null && !VALID_TRANSACTION_TYPES.contains(normalized)) {
            throw new InvalidRequestException(
                    "Unsupported transaction type '" + transactionType + "'. Supported types: DEPOSIT, WITHDRAWAL, TRANSFER");
        }
        return normalized;
    }

    private String normalizeFilter(String value, boolean upperCase) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return upperCase ? trimmed.toUpperCase() : trimmed;
    }

    private Account resolveAccountSafely(Long accountId) {
        if (accountId == null) {
            return null;
        }
        return accountRepository.findById(accountId).orElse(null);
    }

    static String classifyErrorCategory(Throwable failure) {
        if (failure instanceof InsufficientFundsException) {
            return "INSUFFICIENT_FUNDS";
        }
        if (failure instanceof ConflictException) {
            return "ACCOUNT_CONFLICT";
        }
        if (failure instanceof ResourceNotFoundException) {
            return "ACCOUNT_NOT_FOUND";
        }
        if (failure instanceof InvalidRequestException) {
            return "VALIDATION";
        }
        if (failure instanceof RejectedExecutionException) {
            return "EXECUTOR_SATURATED";
        }
        return "INTERNAL_ERROR";
    }

    private SanitizedError sanitizeError(Throwable failure) {
        return switch (classifyErrorCategory(failure)) {
            case "INSUFFICIENT_FUNDS" ->
                    new SanitizedError("INSUFFICIENT_FUNDS", "Insufficient funds for transaction");
            case "ACCOUNT_CONFLICT" ->
                    new SanitizedError("ACCOUNT_CONFLICT", "Account is not active");
            case "ACCOUNT_NOT_FOUND" ->
                    new SanitizedError("ACCOUNT_NOT_FOUND", "Account not found");
            case "VALIDATION" ->
                    new SanitizedError("INVALID_REQUEST", "Invalid transaction request");
            case "EXECUTOR_SATURATED" ->
                    new SanitizedError("EXECUTOR_SATURATED", "Transaction rejected due to service capacity");
            default ->
                    new SanitizedError("INTERNAL_ERROR", "Transaction failed due to an unexpected internal error");
        };
    }

    private String generateFailureReference() {
        return "TXN-FAIL-" + LocalDate.now().format(DATE_FORMAT) + "-" + UUID.randomUUID();
    }

    private record SanitizedError(String code, String message) {
    }
}
