package com.newgen.banking.security;

import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.Customer;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OwnershipAuthorizationServiceTest {

    private AccountRepository accountRepository;
    private BankTransactionRepository bankTransactionRepository;
    private OwnershipAuthorizationService ownershipService;

    private Authentication adminAuth;
    private Authentication customer10Auth;

    @BeforeEach
    void setUp() {
        accountRepository = mock(AccountRepository.class);
        bankTransactionRepository = mock(BankTransactionRepository.class);
        ownershipService = new OwnershipAuthorizationService(accountRepository, bankTransactionRepository);

        adminAuth = new UsernamePasswordAuthenticationToken(
                new AuthenticatedUserPrincipal(1L, null, "ADMIN"),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        customer10Auth = new UsernamePasswordAuthenticationToken(
                new AuthenticatedUserPrincipal(2L, 10L, "CUSTOMER"),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
    }

    @Test
    @DisplayName("Customer can access own customerId but is denied for another customerId")
    void testCanAccessCustomer() {
        assertThat(ownershipService.canAccessCustomer(10L, customer10Auth)).isTrue();
        assertThat(ownershipService.canAccessCustomer(20L, customer10Auth)).isFalse();
        assertThat(ownershipService.canAccessCustomer(20L, adminAuth)).isTrue();
        assertThat(ownershipService.canAccessCustomer(10L, null)).isFalse();
    }

    @Test
    @DisplayName("Customer can access own account but is denied for another customer's account")
    void testCanAccessAccount() {
        Customer customer10 = new Customer();
        customer10.setId(10L);
        Customer customer20 = new Customer();
        customer20.setId(20L);

        Account ownAccount = new Account();
        ownAccount.setId(100L);
        ownAccount.setCustomer(customer10);

        Account otherAccount = new Account();
        otherAccount.setId(200L);
        otherAccount.setCustomer(customer20);

        when(accountRepository.findById(100L)).thenReturn(Optional.of(ownAccount));
        when(accountRepository.findById(200L)).thenReturn(Optional.of(otherAccount));

        assertThat(ownershipService.canAccessAccount(100L, customer10Auth)).isTrue();
        assertThat(ownershipService.canAccessAccount(200L, customer10Auth)).isFalse();
        assertThat(ownershipService.canAccessAccount(100L, 20L, customer10Auth)).isFalse();
        assertThat(ownershipService.canAccessAccount(200L, adminAuth)).isTrue();
    }

    @Test
    @DisplayName("Customer can access transactions involving own account as source or target, denied otherwise")
    void testCanAccessTransaction() {
        Customer customer10 = new Customer();
        customer10.setId(10L);
        Customer customer20 = new Customer();
        customer20.setId(20L);

        Account account10 = new Account();
        account10.setId(100L);
        account10.setCustomer(customer10);

        Account account20 = new Account();
        account20.setId(200L);
        account20.setCustomer(customer20);

        BankTransaction ownTx = new BankTransaction();
        ownTx.setId(1000L);
        ownTx.setTransactionReference("TXN-OWN-1");
        ownTx.setTargetAccount(account10);

        BankTransaction otherTx = new BankTransaction();
        otherTx.setId(2000L);
        otherTx.setTransactionReference("TXN-OTHER-1");
        otherTx.setSourceAccount(account20);

        when(bankTransactionRepository.findById(1000L)).thenReturn(Optional.of(ownTx));
        when(bankTransactionRepository.findById(2000L)).thenReturn(Optional.of(otherTx));
        when(bankTransactionRepository.findByTransactionReference("TXN-OWN-1")).thenReturn(Optional.of(ownTx));
        when(bankTransactionRepository.findByTransactionReference("TXN-OTHER-1")).thenReturn(Optional.of(otherTx));

        assertThat(ownershipService.canAccessTransactionById(1000L, customer10Auth)).isTrue();
        assertThat(ownershipService.canAccessTransactionById(2000L, customer10Auth)).isFalse();
        assertThat(ownershipService.canAccessTransactionByReference("TXN-OWN-1", customer10Auth)).isTrue();
        assertThat(ownershipService.canAccessTransactionByReference("TXN-OTHER-1", customer10Auth)).isFalse();
        assertThat(ownershipService.canAccessTransactionById(2000L, adminAuth)).isTrue();
    }
}
