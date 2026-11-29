package com.newgen.banking.service;

import com.newgen.banking.dto.TransferRequest;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.TransactionAudit;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import com.newgen.banking.repository.TransactionAuditRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * PostgreSQL integration tests verifying that intermediate repository persistence failures
 * inside TransactionService.transfer(...) roll back both account balance updates,
 * the bank_transaction insert, and any transaction_audit inserts atomically.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class TransferRollbackIntegrationTest {

    private static final Long SOURCE_ACCOUNT_ID = 1L;
    private static final Long TARGET_ACCOUNT_ID = 2L;
    private static final BigDecimal TRANSFER_AMOUNT = new BigDecimal("100.00");

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountRepository accountRepository;

    @MockitoSpyBean
    private BankTransactionRepository bankTransactionRepository;

    @MockitoSpyBean
    private TransactionAuditRepository transactionAuditRepository;

    @AfterEach
    void resetSpies() {
        Mockito.reset(bankTransactionRepository, transactionAuditRepository);
    }

    @Test
    @DisplayName("Transfer rolls back both balances when BankTransactionRepository.save fails")
    void testTransferRollbackWhenBankTransactionSaveFails() {
        String errorMessage = "Simulated bank_transaction save failure";
        doThrow(new RuntimeException(errorMessage))
                .when(bankTransactionRepository)
                .save(any(BankTransaction.class));

        assertTransferRollbackOnFailure(
                () -> transactionService.transfer(
                        new TransferRequest(SOURCE_ACCOUNT_ID, TARGET_ACCOUNT_ID, TRANSFER_AMOUNT, "Transfer TX rollback test")),
                errorMessage
        );
    }

    @Test
    @DisplayName("Transfer rolls back both balances and BankTransaction when first TransactionAuditRepository.save fails")
    void testTransferRollbackWhenTransactionAuditSaveFails() {
        String errorMessage = "Simulated first transaction_audit save failure";
        doThrow(new RuntimeException(errorMessage))
                .when(transactionAuditRepository)
                .save(any(TransactionAudit.class));

        assertTransferRollbackOnFailure(
                () -> transactionService.transfer(
                        new TransferRequest(SOURCE_ACCOUNT_ID, TARGET_ACCOUNT_ID, TRANSFER_AMOUNT, "Transfer audit rollback test")),
                errorMessage
        );
    }

    private void assertTransferRollbackOnFailure(Runnable serviceCall, String expectedErrorMessage) {
        Account sourceBefore = accountRepository.findById(SOURCE_ACCOUNT_ID).orElseThrow();
        Account targetBefore = accountRepository.findById(TARGET_ACCOUNT_ID).orElseThrow();

        assertThat(sourceBefore.getStatus()).isEqualTo("ACTIVE");
        assertThat(targetBefore.getStatus()).isEqualTo("ACTIVE");
        assertThat(sourceBefore.getCurrency()).isEqualToIgnoringCase(targetBefore.getCurrency());
        assertThat(sourceBefore.getBalance()).isGreaterThanOrEqualTo(TRANSFER_AMOUNT);

        BigDecimal sourceOriginalBalance = sourceBefore.getBalance();
        BigDecimal targetOriginalBalance = targetBefore.getBalance();
        long txCountBefore = bankTransactionRepository.count();
        long auditCountBefore = transactionAuditRepository.count();

        assertThatThrownBy(serviceCall::run)
                .isInstanceOf(RuntimeException.class)
                .hasMessage(expectedErrorMessage);

        Account sourceAfter = accountRepository.findById(SOURCE_ACCOUNT_ID).orElseThrow();
        Account targetAfter = accountRepository.findById(TARGET_ACCOUNT_ID).orElseThrow();

        assertThat(sourceAfter.getBalance()).isEqualByComparingTo(sourceOriginalBalance);
        assertThat(targetAfter.getBalance()).isEqualByComparingTo(targetOriginalBalance);
        assertThat(bankTransactionRepository.count()).isEqualTo(txCountBefore);
        assertThat(transactionAuditRepository.count()).isEqualTo(auditCountBefore);
    }
}
