package com.newgen.banking.service;

import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.CustomerActivationToken;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.CustomerActivationTokenRepository;
import com.newgen.banking.repository.CustomerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * Performs transactional credential verification and persistent failed-attempt lockout updates
 * without rolling back lockout state when authentication fails.
 */
@Service
public class AuthPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(AuthPersistenceService.class);
    static final int MAX_FAILED_ATTEMPTS = 5;

    private final AppUserRepository appUserRepository;
    private final CustomerRepository customerRepository;
    private final CustomerActivationTokenRepository activationTokenRepository;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthPersistenceService(
            AppUserRepository appUserRepository,
            CustomerRepository customerRepository,
            CustomerActivationTokenRepository activationTokenRepository,
            AccountRepository accountRepository,
            PasswordEncoder passwordEncoder) {
        this.appUserRepository = appUserRepository;
        this.customerRepository = customerRepository;
        this.activationTokenRepository = activationTokenRepository;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public LoginAttemptOutcome verifyAndRecordLoginAttempt(
            String rawEmail,
            String rawPassword,
            String expectedRole,
            long lockDurationMinutes) {
        String normalizedEmail = AppUser.normalizeEmail(rawEmail);
        if (normalizedEmail == null || normalizedEmail.isBlank()) {
            return LoginAttemptOutcome.failure();
        }

        Optional<AppUser> maybeUser = appUserRepository.findByEmailIgnoreCaseForUpdate(normalizedEmail);
        if (maybeUser.isEmpty()) {
            return LoginAttemptOutcome.failure();
        }

        AppUser user = maybeUser.get();
        if (!expectedRole.equals(user.getRole())) {
            log.warn("Rejected login attempt with role mismatch userId={}", user.getId());
            return LoginAttemptOutcome.failure();
        }

        OffsetDateTime now = OffsetDateTime.now();

        if ("LOCKED".equals(user.getStatus())) {
            if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
                log.warn("Rejected login attempt for locked userId={}", user.getId());
                return LoginAttemptOutcome.failure();
            }
            // Expired lock: reset before checking credentials
            user.setStatus("ACTIVE");
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
        }

        if (!"ACTIVE".equals(user.getStatus()) || user.getPasswordHash() == null) {
            log.warn("Rejected login attempt for non-active userId={} status={}", user.getId(), user.getStatus());
            return LoginAttemptOutcome.failure();
        }

        if ("CUSTOMER".equals(expectedRole)) {
            Customer customer = user.getCustomer();
            if (customer == null || !"ACTIVE".equals(customer.getStatus())) {
                log.warn("Rejected login attempt for inactive customer userId={}", user.getId());
                return LoginAttemptOutcome.failure();
            }
        }

        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            int nextAttempts = user.getFailedLoginAttempts() + 1;
            user.setFailedLoginAttempts(nextAttempts);
            if (nextAttempts >= MAX_FAILED_ATTEMPTS) {
                user.setStatus("LOCKED");
                user.setLockedUntil(now.plusMinutes(lockDurationMinutes));
                log.warn("Locked account after {} failed login attempts userId={}", nextAttempts, user.getId());
            } else {
                log.warn("Recorded failed login attempt userId={} attempts={}", user.getId(), nextAttempts);
            }
            appUserRepository.save(user);
            return LoginAttemptOutcome.failure();
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(now);
        AppUser savedUser = appUserRepository.save(user);

        Long customerId = savedUser.getCustomer() != null ? savedUser.getCustomer().getId() : null;
        Integer accountCount = customerId != null ? accountRepository.findByCustomerId(customerId).size() : null;

        return LoginAttemptOutcome.success(savedUser, customerId, accountCount);
    }

    public record LoginAttemptOutcome(boolean authenticated, AppUser user, Long customerId, Integer accountCount) {
        static LoginAttemptOutcome failure() {
            return new LoginAttemptOutcome(false, null, null, null);
        }

        static LoginAttemptOutcome success(AppUser user, Long customerId, Integer accountCount) {
            return new LoginAttemptOutcome(true, user, customerId, accountCount);
        }
    }

    @Transactional
    public PreparedActivationInvitation prepareActivationInvitation(
            Long customerId,
            String tokenHash,
            long expiryHours) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + customerId));

        if (!"ACTIVE".equals(customer.getStatus())) {
            throw new ConflictException("Customer must be ACTIVE to initiate online-banking activation");
        }

        String normalizedEmail = AppUser.normalizeEmail(customer.getEmail());
        if (normalizedEmail == null || normalizedEmail.isBlank() || !normalizedEmail.contains("@")) {
            throw new InvalidRequestException("Customer does not have a valid email address");
        }

        AppUser user = appUserRepository.findByCustomerId(customerId).orElse(null);
        if (user == null) {
            if (appUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                throw new ConflictException("An authentication account with this email already exists");
            }
            user = appUserRepository.save(
                    new AppUser(normalizedEmail, "CUSTOMER", customer, "PENDING_ACTIVATION"));
        } else {
            if ("ACTIVE".equals(user.getStatus())) {
                throw new ConflictException("Customer online banking account is already active");
            }
            if ("DISABLED".equals(user.getStatus())) {
                throw new ConflictException("Customer online banking account is disabled");
            }
            user.setEmail(normalizedEmail);
            user.setStatus("PENDING_ACTIVATION");
            user = appUserRepository.save(user);
        }

        OffsetDateTime now = OffsetDateTime.now();
        activationTokenRepository.revokeActiveTokensForUser(user.getId(), now);

        OffsetDateTime expiresAt = now.plusHours(expiryHours);
        CustomerActivationToken savedToken =
                activationTokenRepository.save(new CustomerActivationToken(user, tokenHash, expiresAt));

        String fullName = (customer.getFirstName() + " " + customer.getLastName()).trim();
        return new PreparedActivationInvitation(
                customer.getId(),
                user.getId(),
                savedToken.getId(),
                user.getEmail(),
                fullName,
                user.getStatus(),
                expiresAt
        );
    }

    @Transactional
    public void revokeActivationTokenOnDeliveryFailure(Long tokenId) {
        if (tokenId == null) {
            return;
        }
        activationTokenRepository.findById(tokenId).ifPresent(token -> {
            if (token.getRevokedAt() == null && token.getUsedAt() == null) {
                token.setRevokedAt(OffsetDateTime.now());
                activationTokenRepository.save(token);
            }
        });
    }

    public record PreparedActivationInvitation(
            Long customerId,
            Long userId,
            Long tokenId,
            String email,
            String customerName,
            String status,
            OffsetDateTime expiresAt
    ) {
    }
}
