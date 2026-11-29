package com.newgen.banking.service;

import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.WithdrawRequest;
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
 * inside TransactionService.deposit(...) and TransactionService.withdraw(...) roll back
 * the account balance update, bank_transaction insert, and transaction_audit insert atomically.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class DepositWithdrawalRollbackIntegrationTest {

    private static final Long TEST_ACCOUNT_ID = 1L;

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
    @DisplayName("Deposit rolls back when BankTransactionRepository.save fails")
    void testDepositRollbackWhenBankTransactionSaveFails() {
        String errorMessage = "Simulated bank_transaction save failure";
        doThrow(new RuntimeException(errorMessage))
                .when(bankTransactionRepository)
                .save(any(BankTransaction.class));

        assertRollbackOnFailure(
                TEST_ACCOUNT_ID,
                () -> transactionService.deposit(
                        new DepositRequest(TEST_ACCOUNT_ID, new BigDecimal("100.00"), "Deposit TX rollback test")),
                errorMessage
        );
    }

    @Test
    @DisplayName("Deposit rolls back when TransactionAuditRepository.save fails")
    void testDepositRollbackWhenTransactionAuditSaveFails() {
        String errorMessage = "Simulated transaction_audit save failure";
        doThrow(new RuntimeException(errorMessage))
                .when(transactionAuditRepository)
                .save(any(TransactionAudit.class));

        assertRollbackOnFailure(
                TEST_ACCOUNT_ID,
                () -> transactionService.deposit(
                        new DepositRequest(TEST_ACCOUNT_ID, new BigDecimal("100.00"), "Deposit audit rollback test")),
                errorMessage
        );
    }

    @Test
    @DisplayName("Withdrawal rolls back when BankTransactionRepository.save fails")
    void testWithdrawRollbackWhenBankTransactionSaveFails() {
        String errorMessage = "Simulated bank_transaction save failure";
        doThrow(new RuntimeException(errorMessage))
                .when(bankTransactionRepository)
                .save(any(BankTransaction.class));

        assertRollbackOnFailure(
                TEST_ACCOUNT_ID,
                () -> transactionService.withdraw(
                        new WithdrawRequest(TEST_ACCOUNT_ID, new BigDecimal("50.00"), "Withdraw TX rollback test")),
                errorMessage
        );
    }

    @Test
    @DisplayName("Withdrawal rolls back when TransactionAuditRepository.save fails")
    void testWithdrawRollbackWhenTransactionAuditSaveFails() {
        String errorMessage = "Simulated transaction_audit save failure";
        doThrow(new RuntimeException(errorMessage))
                .when(transactionAuditRepository)
                .save(any(TransactionAudit.class));

        assertRollbackOnFailure(
                TEST_ACCOUNT_ID,
                () -> transactionService.withdraw(
                        new WithdrawRequest(TEST_ACCOUNT_ID, new BigDecimal("50.00"), "Withdraw audit rollback test")),
                errorMessage
        );
    }

    private void assertRollbackOnFailure(Long accountId, Runnable serviceCall, String expectedErrorMessage) {
        BigDecimal originalBalance = accountRepository.findById(accountId).orElseThrow().getBalance();
        long txCountBefore = bankTransactionRepository.count();
        long auditCountBefore = transactionAuditRepository.count();

        assertThatThrownBy(serviceCall::run)
                .isInstanceOf(RuntimeException.class)
                .hasMessage(expectedErrorMessage);

        BigDecimal balanceAfterRollback = accountRepository.findById(accountId).orElseThrow().getBalance();
        assertThat(balanceAfterRollback).isEqualByComparingTo(originalBalance);
        assertThat(bankTransactionRepository.count()).isEqualTo(txCountBefore);
        assertThat(transactionAuditRepository.count()).isEqualTo(auditCountBefore);
    }
}
