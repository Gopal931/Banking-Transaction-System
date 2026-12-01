package com.newgen.banking.service;

import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.PagedResponse;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.TransactionAudit;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import com.newgen.banking.repository.TransactionAuditRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;


 //Service handling atomic banking transactions.

@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SUPPORTED_TYPES = Set.of("DEPOSIT", "WITHDRAWAL", "TRANSFER");
    private static final Set<String> SUPPORTED_STATUSES = Set.of("PENDING", "SUCCESS", "FAILED", "REVERSED");
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "amount", "id", "transactionType", "status");
    private static final OffsetDateTime FILTER_MIN_TIME = OffsetDateTime.of(1970, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime FILTER_MAX_TIME = OffsetDateTime.of(9999, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final AccountRepository accountRepository;
    private final BankTransactionRepository bankTransactionRepository;
    private final TransactionAuditRepository transactionAuditRepository;

    public TransactionService(AccountRepository accountRepository,
                              BankTransactionRepository bankTransactionRepository,
                              TransactionAuditRepository transactionAuditRepository) {
        this.accountRepository = accountRepository;
        this.bankTransactionRepository = bankTransactionRepository;
        this.transactionAuditRepository = transactionAuditRepository;
    }

    
    @Transactional
    public TransactionResponse deposit(DepositRequest request) {
        return executeDeposit(request, null);
    }

    @Transactional
    public TransactionResponse deposit(DepositRequest request, String idempotencyKey) {
        return executeDeposit(request, idempotencyKey);
    }

    private TransactionResponse executeDeposit(DepositRequest request, String idempotencyKey) {
        BigDecimal amount = validatePositiveAmount(request.getAmount(), "Deposit");
        Account account = lockAndValidateActiveAccount(request.getAccountId());

        BigDecimal previousBalance = account.getBalance();
        BigDecimal newBalance = previousBalance.add(amount);
        OffsetDateTime now = OffsetDateTime.now();

        account.setBalance(newBalance);
        account.setUpdatedAt(now);
        accountRepository.save(account);

        String description = resolveDescription(request.getDescription(), "Account Deposit");
        BankTransaction savedTx = saveTransaction(
                null, account, "DEPOSIT", amount, account.getCurrency(), description, now, idempotencyKey);
        saveAudit(savedTx, account, "CREDIT", amount, previousBalance, newBalance, now);

        return TransactionResponse.fromEntity(savedTx, newBalance);
    }

    @Transactional
    public TransactionResponse withdraw(WithdrawRequest request) {
        return executeWithdraw(request, null);
    }

    @Transactional
    public TransactionResponse withdraw(WithdrawRequest request, String idempotencyKey) {
        return executeWithdraw(request, idempotencyKey);
    }

    private TransactionResponse executeWithdraw(WithdrawRequest request, String idempotencyKey) {
        BigDecimal amount = validatePositiveAmount(request.getAmount(), "Withdrawal");
        Account account = lockAndValidateActiveAccount(request.getAccountId());

        BigDecimal previousBalance = account.getBalance();
        if (previousBalance.compareTo(amount) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient funds in account " + account.getAccountNumber() +
                            " (available: " + previousBalance + ", requested: " + amount + ")");
        }

        BigDecimal newBalance = previousBalance.subtract(amount);
        OffsetDateTime now = OffsetDateTime.now();

        account.setBalance(newBalance);
        account.setUpdatedAt(now);
        accountRepository.save(account);

        String description = resolveDescription(request.getDescription(), "Account Withdrawal");
        BankTransaction savedTx = saveTransaction(
                account, null, "WITHDRAWAL", amount, account.getCurrency(), description, now, idempotencyKey);
        saveAudit(savedTx, account, "DEBIT", amount, previousBalance, newBalance, now);

        return TransactionResponse.fromEntity(savedTx, newBalance);
    }

    /**
     * Atomically transfers funds between two active accounts of the same currency.
     * Locks accounts in deterministic ascending ID order to prevent deadlocks,
     * creates one TRANSFER BankTransaction, and records DEBIT and CREDIT audit entries.
     */
    @Transactional
    public TransactionResponse transfer(TransferRequest request) {
        return executeTransfer(request, null);
    }

    @Transactional
    public TransactionResponse transfer(TransferRequest request, String idempotencyKey) {
        return executeTransfer(request, idempotencyKey);
    }

    private TransactionResponse executeTransfer(TransferRequest request, String idempotencyKey) {
        if (request.getSourceAccountId() == null || request.getTargetAccountId() == null) {
            throw new InvalidRequestException("Source and target account IDs are required");
        }
        if (request.getSourceAccountId().equals(request.getTargetAccountId())) {
            throw new InvalidRequestException("Source and target accounts must be different");
        }

        BigDecimal amount = validatePositiveAmount(request.getAmount(), "Transfer");

        Long sourceId = request.getSourceAccountId();
        Long targetId = request.getTargetAccountId();
        Long firstLockId = sourceId < targetId ? sourceId : targetId;
        Long secondLockId = sourceId < targetId ? targetId : sourceId;

        Account firstLocked = lockAndValidateActiveAccount(firstLockId);
        Account secondLocked = lockAndValidateActiveAccount(secondLockId);

        Account sourceAccount = sourceId.equals(firstLockId) ? firstLocked : secondLocked;
        Account targetAccount = targetId.equals(firstLockId) ? firstLocked : secondLocked;

        if (!sourceAccount.getCurrency().equalsIgnoreCase(targetAccount.getCurrency())) {
            throw new InvalidRequestException(
                    "Currency mismatch between source (" + sourceAccount.getCurrency() +
                            ") and target (" + targetAccount.getCurrency() + ") accounts");
        }

        BigDecimal sourcePreviousBalance = sourceAccount.getBalance();
        if (sourcePreviousBalance.compareTo(amount) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient funds in source account " + sourceAccount.getAccountNumber() +
                            " (available: " + sourcePreviousBalance + ", requested: " + amount + ")");
        }

        BigDecimal targetPreviousBalance = targetAccount.getBalance();
        BigDecimal sourceNewBalance = sourcePreviousBalance.subtract(amount);
        BigDecimal targetNewBalance = targetPreviousBalance.add(amount);
        OffsetDateTime now = OffsetDateTime.now();

        sourceAccount.setBalance(sourceNewBalance);
        sourceAccount.setUpdatedAt(now);
        accountRepository.save(sourceAccount);

        targetAccount.setBalance(targetNewBalance);
        targetAccount.setUpdatedAt(now);
        accountRepository.save(targetAccount);

        String description = resolveDescription(request.getDescription(), "Account Transfer");
        BankTransaction savedTx = saveTransaction(
                sourceAccount, targetAccount, "TRANSFER", amount, sourceAccount.getCurrency(),
                description, now, idempotencyKey);

        saveAudit(savedTx, sourceAccount, "DEBIT", amount, sourcePreviousBalance, sourceNewBalance, now);
        saveAudit(savedTx, targetAccount, "CREDIT", amount, targetPreviousBalance, targetNewBalance, now);

        return TransactionResponse.fromEntity(savedTx, sourceNewBalance);
    }

    @Transactional(readOnly = true)
    public Optional<TransactionResponse> findByIdempotencyKey(String idempotencyKey) {
        return bankTransactionRepository.findByIdempotencyKey(idempotencyKey)
                .map(TransactionResponse::fromEntity);
    }

     //Retrieves a transaction by its database ID.
    @Transactional(readOnly = true)
    public TransactionResponse getTransactionById(Long id) {
        BankTransaction tx = bankTransactionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found with id: " + id));
        return TransactionResponse.fromEntity(tx);
    }

     //Retrieves a transaction by its unique transaction reference.
    @Transactional(readOnly = true)
    public TransactionResponse getTransactionByReference(String reference) {
        if (reference == null || reference.isBlank()) {
            throw new InvalidRequestException("Transaction reference must not be blank");
        }
        String trimmedRef = reference.trim();
        BankTransaction tx = bankTransactionRepository.findByTransactionReference(trimmedRef)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found with reference: " + trimmedRef));
        return TransactionResponse.fromEntity(tx);
    }


    //Retrieves paginated transaction history for an account (as source or target), newest first.
    
    @Transactional(readOnly = true)
    public PagedResponse<TransactionResponse> getAccountTransactions(Long accountId, int page, int size) {
        return getAccountTransactions(accountId, null, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public PagedResponse<TransactionResponse> getAccountTransactions(
            Long accountId,
            String transactionType,
            LocalDate startDate,
            LocalDate endDate,
            int page,
            int size) {
        if (page < 0) {
            throw new InvalidRequestException("Page number must be zero or positive");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        String normalizedType = (transactionType != null && !transactionType.isBlank())
                ? transactionType.trim().toUpperCase()
                : null;
        if (normalizedType != null && !SUPPORTED_TYPES.contains(normalizedType)) {
            throw new InvalidRequestException(
                    "Unsupported transaction type '" + transactionType +
                            "'. Supported types: DEPOSIT, WITHDRAWAL, TRANSFER");
        }

        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new InvalidRequestException("startDate must not be after endDate");
        }

        if (!accountRepository.existsById(accountId)) {
            throw new ResourceNotFoundException("Account not found with id: " + accountId);
        }

        OffsetDateTime startDateTime = startDate != null
                ? startDate.atStartOfDay().atOffset(ZoneOffset.UTC)
                : FILTER_MIN_TIME;
        OffsetDateTime endDateTime = endDate != null
                ? endDate.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)
                : FILTER_MAX_TIME;

        Pageable pageable = PageRequest.of(
                page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<TransactionResponse> transactions = (normalizedType == null && startDate == null && endDate == null)
                ? bankTransactionRepository.findByAccountId(accountId, pageable).map(TransactionResponse::fromEntity)
                : bankTransactionRepository.findByAccountIdWithFilters(
                        accountId, normalizedType, startDateTime, endDateTime, pageable)
                        .map(TransactionResponse::fromEntity);

        return PagedResponse.fromPage(transactions);
    }

    /**
     * Admin search across all banking transactions with server-side filtering, sorting, and pagination.
     */
    @Transactional(readOnly = true)
    public PagedResponse<TransactionResponse> searchAllTransactions(
            String search,
            String transactionType,
            String status,
            LocalDate startDate,
            LocalDate endDate,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        if (page < 0) {
            throw new InvalidRequestException("Page number must be zero or positive");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        String normalizedSearch = (search != null && !search.isBlank()) ? search.trim() : null;
        String normalizedType = (transactionType != null && !transactionType.isBlank())
                ? transactionType.trim().toUpperCase()
                : null;
        if (normalizedType != null && !SUPPORTED_TYPES.contains(normalizedType)) {
            throw new InvalidRequestException(
                    "Unsupported transaction type '" + transactionType +
                            "'. Supported types: DEPOSIT, WITHDRAWAL, TRANSFER");
        }

        String normalizedStatus = (status != null && !status.isBlank())
                ? status.trim().toUpperCase()
                : null;
        if (normalizedStatus != null && !SUPPORTED_STATUSES.contains(normalizedStatus)) {
            throw new InvalidRequestException(
                    "Unsupported transaction status '" + status +
                            "'. Supported statuses: PENDING, SUCCESS, FAILED, REVERSED");
        }

        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new InvalidRequestException("startDate must not be after endDate");
        }

        String normalizedSortBy = (sortBy != null && !sortBy.isBlank()) ? sortBy.trim() : "createdAt";
        if (!ALLOWED_SORT_FIELDS.contains(normalizedSortBy)) {
            throw new InvalidRequestException(
                    "Unsupported sort field '" + sortBy +
                            "'. Supported fields: createdAt, amount, id, transactionType, status");
        }

        String normalizedSortDir = (sortDir != null && !sortDir.isBlank()) ? sortDir.trim().toLowerCase() : "desc";
        if (!"asc".equals(normalizedSortDir) && !"desc".equals(normalizedSortDir)) {
            throw new InvalidRequestException("sortDir must be 'asc' or 'desc'");
        }

        Sort.Direction direction = "asc".equals(normalizedSortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort sort = "id".equals(normalizedSortBy)
                ? Sort.by(new Sort.Order(direction, "id"))
                : Sort.by(new Sort.Order(direction, normalizedSortBy), Sort.Order.desc("id"));

        OffsetDateTime startDateTime = startDate != null
                ? startDate.atStartOfDay().atOffset(ZoneOffset.UTC)
                : FILTER_MIN_TIME;
        OffsetDateTime endDateTime = endDate != null
                ? endDate.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)
                : FILTER_MAX_TIME;

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<TransactionResponse> transactions = bankTransactionRepository.searchTransactions(
                        normalizedSearch,
                        normalizedType,
                        normalizedStatus,
                        startDateTime,
                        endDateTime,
                        pageable)
                .map(TransactionResponse::fromEntityWithDetails);

        return PagedResponse.fromPage(transactions);
    }

    private BigDecimal validatePositiveAmount(BigDecimal rawAmount, String operation) {
        if (rawAmount == null) {
            throw new InvalidRequestException(operation + " amount is required");
        }
        BigDecimal scaled = rawAmount.setScale(2, RoundingMode.HALF_UP);
        if (scaled.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidRequestException(operation + " amount must be greater than zero");
        }
        return scaled;
    }

    private Account lockAndValidateActiveAccount(Long accountId) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id: " + accountId));
        if (!"ACTIVE".equals(account.getStatus())) {
            throw new ConflictException(
                    "Account " + account.getAccountNumber() + " is not active (current status: " + account.getStatus() + ")");
        }
        return account;
    }

    private String resolveDescription(String description, String defaultText) {
        return (description != null && !description.isBlank()) ? description.trim() : defaultText;
    }

    private BankTransaction saveTransaction(Account sourceAccount, Account targetAccount, String type,
                                            BigDecimal amount, String currency, String description,
                                            OffsetDateTime now, String idempotencyKey) {
        BankTransaction transaction = new BankTransaction();
        transaction.setTransactionReference(generateUniqueReference());
        transaction.setIdempotencyKey(idempotencyKey);
        transaction.setSourceAccount(sourceAccount);
        transaction.setTargetAccount(targetAccount);
        transaction.setTransactionType(type);
        transaction.setAmount(amount);
        transaction.setCurrency(currency);
        transaction.setStatus("SUCCESS");
        transaction.setDescription(description);
        transaction.setCreatedAt(now);
        BankTransaction saved = bankTransactionRepository.save(transaction);
        log.debug("Persisted {} transaction txRef={}", type, saved.getTransactionReference());
        return saved;
    }

    private void saveAudit(BankTransaction transaction, Account account, String actionType,
                           BigDecimal amount, BigDecimal balanceBefore, BigDecimal balanceAfter, OffsetDateTime now) {
        TransactionAudit audit = new TransactionAudit();
        audit.setTransaction(transaction);
        audit.setAccount(account);
        audit.setActionType(actionType);
        audit.setAmount(amount);
        audit.setBalanceBefore(balanceBefore);
        audit.setBalanceAfter(balanceAfter);
        audit.setCreatedAt(now);
        transactionAuditRepository.save(audit);
    }

    private String generateUniqueReference() {
        return "TXN-" + LocalDate.now().format(DATE_FORMAT) + "-" + UUID.randomUUID();
    }
}
