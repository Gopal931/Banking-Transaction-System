package com.newgen.banking.security;

import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Evaluates principal-based resource ownership for CUSTOMER-role requests while preserving ADMIN access.
 */
@Service("ownershipService")
public class OwnershipAuthorizationService {

    private final AccountRepository accountRepository;
    private final BankTransactionRepository bankTransactionRepository;

    public OwnershipAuthorizationService(
            AccountRepository accountRepository,
            BankTransactionRepository bankTransactionRepository) {
        this.accountRepository = accountRepository;
        this.bankTransactionRepository = bankTransactionRepository;
    }

    public boolean canAccessCustomer(Long customerId, Authentication authentication) {
        AuthenticatedUserPrincipal principal = extractPrincipal(authentication);
        if (principal == null) {
            return false;
        }
        if (isAdmin(principal)) {
            return true;
        }
        return isCustomer(principal)
                && principal.getCustomerId() != null
                && principal.getCustomerId().equals(customerId);
    }

    @Transactional(readOnly = true)
    public boolean canAccessAccount(Long accountId, Authentication authentication) {
        return canAccessAccount(accountId, null, authentication);
    }

    @Transactional(readOnly = true)
    public boolean canAccessAccount(Long accountId, Long requestedCustomerId, Authentication authentication) {
        AuthenticatedUserPrincipal principal = extractPrincipal(authentication);
        if (principal == null) {
            return false;
        }
        if (isAdmin(principal)) {
            return true;
        }
        if (!isCustomer(principal) || principal.getCustomerId() == null) {
            return false;
        }
        if (requestedCustomerId != null && !principal.getCustomerId().equals(requestedCustomerId)) {
            return false;
        }
        Optional<Account> maybeAccount = accountRepository.findById(accountId);
        // Let non-existent account IDs proceed to service layer to return 404 Not Found
        if (maybeAccount.isEmpty()) {
            return true;
        }
        Account account = maybeAccount.get();
        return account.getCustomer() != null
                && principal.getCustomerId().equals(account.getCustomer().getId());
    }

    @Transactional(readOnly = true)
    public boolean canAccessTransactionById(Long transactionId, Authentication authentication) {
        AuthenticatedUserPrincipal principal = extractPrincipal(authentication);
        if (principal == null) {
            return false;
        }
        if (isAdmin(principal)) {
            return true;
        }
        if (!isCustomer(principal) || principal.getCustomerId() == null) {
            return false;
        }
        Optional<BankTransaction> maybeTx = bankTransactionRepository.findById(transactionId);
        if (maybeTx.isEmpty()) {
            return true;
        }
        return isTransactionOwnedByCustomer(maybeTx.get(), principal.getCustomerId());
    }

    @Transactional(readOnly = true)
    public boolean canAccessTransactionByReference(String reference, Authentication authentication) {
        AuthenticatedUserPrincipal principal = extractPrincipal(authentication);
        if (principal == null) {
            return false;
        }
        if (isAdmin(principal)) {
            return true;
        }
        if (!isCustomer(principal) || principal.getCustomerId() == null) {
            return false;
        }
        if (reference == null || reference.isBlank()) {
            return true;
        }
        Optional<BankTransaction> maybeTx = bankTransactionRepository.findByTransactionReference(reference.trim());
        if (maybeTx.isEmpty()) {
            return true;
        }
        return isTransactionOwnedByCustomer(maybeTx.get(), principal.getCustomerId());
    }

    private boolean isTransactionOwnedByCustomer(BankTransaction tx, Long customerId) {
        boolean ownsSource = tx.getSourceAccount() != null
                && tx.getSourceAccount().getCustomer() != null
                && customerId.equals(tx.getSourceAccount().getCustomer().getId());
        boolean ownsTarget = tx.getTargetAccount() != null
                && tx.getTargetAccount().getCustomer() != null
                && customerId.equals(tx.getTargetAccount().getCustomer().getId());
        return ownsSource || ownsTarget;
    }

    private AuthenticatedUserPrincipal extractPrincipal(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof AuthenticatedUserPrincipal authPrincipal) {
            return authPrincipal;
        }
        return null;
    }

    private boolean isAdmin(AuthenticatedUserPrincipal principal) {
        return "ADMIN".equals(principal.getRole());
    }

    private boolean isCustomer(AuthenticatedUserPrincipal principal) {
        return "CUSTOMER".equals(principal.getRole());
    }
}
