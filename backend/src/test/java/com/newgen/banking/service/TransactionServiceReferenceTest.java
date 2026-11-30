package com.newgen.banking.service;

import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.TransactionAudit;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import com.newgen.banking.repository.TransactionAuditRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceReferenceTest {

    private static final Pattern UUID_REFERENCE_PATTERN = Pattern.compile(
            "^TXN-\\d{8}-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private BankTransactionRepository bankTransactionRepository;

    @Mock
    private TransactionAuditRepository transactionAuditRepository;

    @Test
    @DisplayName("Generated transaction references use TXN-yyyyMMdd-<full-UUID>, fit VARCHAR(64), are unique, and skip pre-insert SELECT")
    void testUuidTransactionReferenceFormatUniquenessAndNoPreInsertLookup() {
        Customer owner = new Customer("Alex", "Morgan", "alex@example.com", "+1-555-0101", "ACTIVE");
        owner.setId(1L);
        Account account = new Account(owner, "ACCT-CHK-8921", "CHECKING", new BigDecimal("1000.00"), "USD", "ACTIVE");
        account.setId(1L);

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        AtomicLong txIds = new AtomicLong(1);
        when(bankTransactionRepository.save(any(BankTransaction.class))).thenAnswer(inv -> {
            BankTransaction tx = inv.getArgument(0);
            tx.setId(txIds.getAndIncrement());
            return tx;
        });
        when(transactionAuditRepository.save(any(TransactionAudit.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionService service = new TransactionService(
                accountRepository, bankTransactionRepository, transactionAuditRepository);

        Set<String> generatedRefs = new HashSet<>();
        int count = 1000;
        for (int i = 0; i < count; i++) {
            TransactionResponse response = service.deposit(
                    new DepositRequest(1L, new BigDecimal("1.00"), "Ref test " + i));
            String ref = response.getTransactionReference();
            assertThat(ref).matches(UUID_REFERENCE_PATTERN);
            assertThat(ref.length()).isEqualTo(49).isLessThanOrEqualTo(64);
            generatedRefs.add(ref);
        }

        assertThat(generatedRefs).hasSize(count);
        verify(bankTransactionRepository, never()).findByTransactionReference(anyString());
    }
}
