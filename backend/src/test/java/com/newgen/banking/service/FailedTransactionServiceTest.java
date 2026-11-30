package com.newgen.banking.service;

import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.exception.TransactionTimeoutException;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.FailedTransaction;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.FailedTransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FailedTransactionServiceTest {

    @Mock
    private FailedTransactionRepository failedTransactionRepository;

    @Mock
    private AccountRepository accountRepository;

    private FailedTransactionService failedTransactionService;
    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        failedTransactionService = new FailedTransactionService(failedTransactionRepository, accountRepository);
    }

    @AfterEach
    void tearDown() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("1. Maps InsufficientFundsException to INSUFFICIENT_FUNDS with sanitized message")
    void testInsufficientFundsMapping() {
        Account source = createAccount(10L, "ACCT-1001");
        when(accountRepository.findById(10L)).thenReturn(Optional.of(source));

        failedTransactionService.recordFailure(
                "WITHDRAWAL", 10L, null, new BigDecimal("500.00"),
                new InsufficientFundsException("Insufficient funds in account ACCT-1001 (available: 100.00)"));

        FailedTransaction saved = captureSavedFailure();
        assertThat(saved.getTransactionReference()).startsWith("TXN-FAIL-");
        assertThat(saved.getTransactionReference().length()).isLessThanOrEqualTo(64);
        assertThat(saved.getSourceAccount()).isSameAs(source);
        assertThat(saved.getTargetAccount()).isNull();
        assertThat(saved.getTransactionType()).isEqualTo("WITHDRAWAL");
        assertThat(saved.getAmount()).isEqualByComparingTo("500.00");
        assertThat(saved.getErrorCode()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(saved.getErrorMessage()).isEqualTo("Insufficient funds for transaction");
        assertThat(saved.getErrorMessage()).doesNotContain("ACCT-1001");
        assertThat(saved.getFailedAt()).isNotNull();
    }

    @Test
    @DisplayName("2. Maps ConflictException (frozen/inactive account) to ACCOUNT_CONFLICT")
    void testFrozenInactiveAccountMapping() {
        Account target = createAccount(20L, "ACCT-FRZ-1");
        when(accountRepository.findById(20L)).thenReturn(Optional.of(target));

        failedTransactionService.recordFailure(
                "DEPOSIT", null, 20L, new BigDecimal("250.00"),
                new ConflictException("Account ACCT-FRZ-1 is not active (current status: FROZEN)"));

        FailedTransaction saved = captureSavedFailure();
        assertThat(saved.getSourceAccount()).isNull();
        assertThat(saved.getTargetAccount()).isSameAs(target);
        assertThat(saved.getErrorCode()).isEqualTo("ACCOUNT_CONFLICT");
        assertThat(saved.getErrorMessage()).isEqualTo("Account is not active");
        assertThat(saved.getErrorMessage()).doesNotContain("ACCT-FRZ-1");
    }

    @Test
    @DisplayName("3. Maps ResourceNotFoundException with NULL foreign key when account is missing")
    void testMissingAccountUsesNullForeignKey() {
        Account source = createAccount(10L, "ACCT-1001");
        when(accountRepository.findById(10L)).thenReturn(Optional.of(source));
        when(accountRepository.findById(999L)).thenReturn(Optional.empty());

        failedTransactionService.recordFailure(
                "TRANSFER", 10L, 999L, new BigDecimal("100.00"),
                new ResourceNotFoundException("Account not found with id: 999"));

        FailedTransaction saved = captureSavedFailure();
        assertThat(saved.getSourceAccount()).isSameAs(source);
        assertThat(saved.getTargetAccount()).isNull();
        assertThat(saved.getErrorCode()).isEqualTo("ACCOUNT_NOT_FOUND");
        assertThat(saved.getErrorMessage()).isEqualTo("Account not found");
    }

    @Test
    @DisplayName("4. Maps valid business InvalidRequestException to INVALID_REQUEST")
    void testValidBusinessValidationFailureMapping() {
        Account source = createAccount(10L, "ACCT-USD");
        Account target = createAccount(20L, "ACCT-EUR");
        when(accountRepository.findById(10L)).thenReturn(Optional.of(source));
        when(accountRepository.findById(20L)).thenReturn(Optional.of(target));

        failedTransactionService.recordFailure(
                "TRANSFER", 10L, 20L, new BigDecimal("150.00"),
                new InvalidRequestException("Currency mismatch between source (USD) and target (EUR) accounts"));

        FailedTransaction saved = captureSavedFailure();
        assertThat(saved.getErrorCode()).isEqualTo("INVALID_REQUEST");
        assertThat(saved.getErrorMessage()).isEqualTo("Invalid transaction request");
    }

    @Test
    @DisplayName("5. Maps RejectedExecutionException to EXECUTOR_SATURATED without exposing pool internals")
    void testExecutorRejectionMapping() {
        Account target = createAccount(20L, "ACCT-1002");
        when(accountRepository.findById(20L)).thenReturn(Optional.of(target));

        failedTransactionService.recordFailure(
                "DEPOSIT", null, 20L, new BigDecimal("75.00"),
                new RejectedExecutionException("Task FutureTask@abc rejected from ThreadPoolExecutor"));

        FailedTransaction saved = captureSavedFailure();
        assertThat(saved.getErrorCode()).isEqualTo("EXECUTOR_SATURATED");
        assertThat(saved.getErrorMessage()).isEqualTo("Transaction rejected due to service capacity");
        assertThat(saved.getErrorMessage()).doesNotContain("ThreadPoolExecutor");
    }

    @Test
    @DisplayName("6. Sanitizes unexpected exceptions without leaking SQL, credentials, or raw messages")
    void testUnexpectedExceptionSanitization() {
        Account target = createAccount(20L, "ACCT-1002");
        when(accountRepository.findById(20L)).thenReturn(Optional.of(target));

        failedTransactionService.recordFailure(
                "DEPOSIT", null, 20L, new BigDecimal("90.00"),
                new DataAccessResourceFailureException(
                        "ERROR: connection to jdbc:postgresql://localhost:5432/banking_db password=secret failed"));

        FailedTransaction saved = captureSavedFailure();
        assertThat(saved.getErrorCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(saved.getErrorMessage()).isEqualTo("Transaction failed due to an unexpected internal error");
        assertThat(saved.getErrorMessage()).doesNotContain("jdbc:postgresql");
        assertThat(saved.getErrorMessage()).doesNotContain("secret");
    }

    @Test
    @DisplayName("7. Skips persistence for invalid amounts or unsupported transaction types")
    void testInvalidAmountAndTypeSkipped() {
        failedTransactionService.recordFailure(
                "DEPOSIT", null, 1L, null, new InvalidRequestException("Amount required"));
        failedTransactionService.recordFailure(
                "DEPOSIT", null, 1L, BigDecimal.ZERO, new InvalidRequestException("Amount > 0"));
        failedTransactionService.recordFailure(
                "WITHDRAWAL", 1L, null, new BigDecimal("-10.00"), new InvalidRequestException("Amount > 0"));
        failedTransactionService.recordFailure(
                "UNKNOWN", 1L, null, new BigDecimal("10.00"), new InvalidRequestException("Unknown type"));
        failedTransactionService.recordFailure(
                null, 1L, null, new BigDecimal("10.00"), new InvalidRequestException("Null type"));

        verify(failedTransactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("8. Persistence exception in FailedTransactionService never masks the original banking exception")
    void testFailureRecordingPersistenceExceptionDoesNotMaskOriginal() {
        when(accountRepository.findById(10L)).thenReturn(Optional.empty());
        doThrow(new DataAccessResourceFailureException("DB write failed"))
                .when(failedTransactionRepository).save(any(FailedTransaction.class));

        assertThatCode(() -> failedTransactionService.recordFailure(
                "WITHDRAWAL", 10L, null, new BigDecimal("50.00"),
                new InsufficientFundsException("Insufficient funds")))
                .doesNotThrowAnyException();

        // Also verify IdempotentTransactionService outer try/catch protects against commit-time exceptions
        TransactionService failingTxService = org.mockito.Mockito.mock(TransactionService.class);
        when(failingTxService.withdraw(any(WithdrawRequest.class), any()))
                .thenThrow(new InsufficientFundsException("Original insufficient funds"));

        FailedTransactionService commitFailingService = org.mockito.Mockito.mock(FailedTransactionService.class);
        doThrow(new DataAccessResourceFailureException("Commit failed"))
                .when(commitFailingService).recordFailure(any(), any(), any(), any(), any());

        executor = Executors.newSingleThreadExecutor();
        ConcurrentTransactionProcessor processor = new ConcurrentTransactionProcessor(executor, 5_000L);
        IdempotentTransactionService orchestrator =
                new IdempotentTransactionService(failingTxService, processor, commitFailingService);

        assertThatThrownBy(() -> orchestrator.withdraw(
                new WithdrawRequest(10L, new BigDecimal("50.00"), "Test"), null))
                .isInstanceOf(InsufficientFundsException.class)
                .hasMessage("Original insufficient funds");
    }

    @Test
    @DisplayName("9. TransactionTimeoutException is not recorded as a confirmed financial failure")
    void testTransactionTimeoutDoesNotRecordFailure() {
        TransactionService timeoutTxService = org.mockito.Mockito.mock(TransactionService.class);
        ConcurrentTransactionProcessor timeoutProcessor = org.mockito.Mockito.mock(ConcurrentTransactionProcessor.class);
        when(timeoutProcessor.execute(any()))
                .thenThrow(new TransactionTimeoutException("Timed out", new TimeoutException("Timeout")));
        IdempotentTransactionService timeoutOrchestrator =
                new IdempotentTransactionService(timeoutTxService, timeoutProcessor, failedTransactionService);

        assertThatThrownBy(() -> timeoutOrchestrator.withdraw(
                new WithdrawRequest(10L, new BigDecimal("50.00"), "Timeout"), null))
                .isInstanceOf(TransactionTimeoutException.class);
        verify(failedTransactionRepository, never()).save(any());
    }

    private FailedTransaction captureSavedFailure() {
        ArgumentCaptor<FailedTransaction> captor = ArgumentCaptor.forClass(FailedTransaction.class);
        verify(failedTransactionRepository).save(captor.capture());
        return captor.getValue();
    }

    private Account createAccount(Long id, String accountNumber) {
        Customer customer = new Customer("Jane", "Doe", "jane@example.com", "+1-555-0000", "ACTIVE");
        customer.setId(1L);
        Account account = new Account(customer, accountNumber, "CHECKING", new BigDecimal("100.00"), "USD", "ACTIVE");
        account.setId(id);
        return account;
    }
}
