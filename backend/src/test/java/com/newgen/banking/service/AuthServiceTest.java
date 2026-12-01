package com.newgen.banking.service;

import com.newgen.banking.dto.ActivateAccountRequest;
import com.newgen.banking.dto.ActivationInvitationResponse;
import com.newgen.banking.dto.ActivationValidationResponse;
import com.newgen.banking.dto.AuthResponse;
import com.newgen.banking.dto.CustomerRequest;
import com.newgen.banking.dto.LoginRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.DuplicateEmailException;
import com.newgen.banking.exception.EmailDeliveryException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.exception.UnauthorizedException;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.CustomerActivationToken;
import com.newgen.banking.model.RevokedJwt;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.CustomerActivationTokenRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.repository.RevokedJwtRepository;
import com.newgen.banking.security.JwtProperties;
import com.newgen.banking.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AppUserRepository appUserRepository;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private CustomerActivationTokenRepository activationTokenRepository;

    @Mock
    private RevokedJwtRepository revokedJwtRepository;

    @Mock
    private EmailDeliveryService emailDeliveryService;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthPersistenceService authPersistenceService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setSecret(Base64.getEncoder().encodeToString(
                "unit-test-auth-service-jwt-secret-key-256-bits!!".getBytes(StandardCharsets.UTF_8)));
        jwtProperties.setExpirationMs(3_600_000L);
        jwtService = new JwtService(jwtProperties);
        authPersistenceService = new AuthPersistenceService(
                appUserRepository, customerRepository, activationTokenRepository, accountRepository, passwordEncoder);
        authService = new AuthService(
                authPersistenceService,
                appUserRepository,
                customerRepository,
                accountRepository,
                activationTokenRepository,
                revokedJwtRepository,
                jwtService,
                passwordEncoder,
                emailDeliveryService,
                new MockEnvironment(),
                15L,
                true,
                false,
                "http://localhost:5173"
        );
    }

    @Test
    @DisplayName("1. Admin and customer (with 0 accounts) logins succeed and return JWT")
    void testAdminAndZeroAccountCustomerLogin() {
        AppUser admin = new AppUser("admin@newgenbank.local", "ADMIN", null, "ACTIVE");
        admin.setId(1L);
        admin.setPasswordHash(passwordEncoder.encode("AdminPass@123"));
        when(appUserRepository.findByEmailIgnoreCaseForUpdate("admin@newgenbank.local"))
                .thenReturn(Optional.of(admin));
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse adminAuth = authService.adminLogin(new LoginRequest("admin@newgenbank.local", "AdminPass@123"));
        assertThat(adminAuth.role()).isEqualTo("ADMIN");
        assertThat(adminAuth.customerId()).isNull();
        assertThat(adminAuth.accountCount()).isNull();
        assertThat(adminAuth.accessToken()).isNotBlank();

        Customer customer = new Customer("Alex", "Morgan", "alex@example.com", "+1-555-0101", "ACTIVE");
        customer.setId(50L);
        AppUser customerUser = new AppUser("alex@example.com", "CUSTOMER", customer, "ACTIVE");
        customerUser.setId(2L);
        customerUser.setPasswordHash(passwordEncoder.encode("CustPass@123"));

        when(appUserRepository.findByEmailIgnoreCaseForUpdate("alex@example.com"))
                .thenReturn(Optional.of(customerUser));
        when(accountRepository.findByCustomerId(50L)).thenReturn(List.of());

        AuthResponse custAuth = authService.customerLogin(new LoginRequest("alex@example.com", "CustPass@123"));
        assertThat(custAuth.role()).isEqualTo("CUSTOMER");
        assertThat(custAuth.customerId()).isEqualTo(50L);
        assertThat(custAuth.accountCount()).isZero();
        assertThat(custAuth.accessToken()).isNotBlank();
    }

    @Test
    @DisplayName("2. Invalid password locks after 5 attempts, expired lock unlocks, and success resets counter")
    void testLockoutExpiredLockAndReset() {
        AppUser admin = new AppUser("admin@newgenbank.local", "ADMIN", null, "ACTIVE");
        admin.setId(1L);
        admin.setPasswordHash(passwordEncoder.encode("Correct@123"));
        when(appUserRepository.findByEmailIgnoreCaseForUpdate("admin@newgenbank.local"))
                .thenReturn(Optional.of(admin));
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> authService.adminLogin(
                    new LoginRequest("admin@newgenbank.local", "Wrong@123")))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessage("Invalid email or password");
        }
        assertThat(admin.getStatus()).isEqualTo("LOCKED");
        assertThat(admin.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(admin.getLockedUntil()).isAfter(OffsetDateTime.now());

        // Locked account rejects even correct password with generic 401
        assertThatThrownBy(() -> authService.adminLogin(
                new LoginRequest("admin@newgenbank.local", "Correct@123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");

        // Expired lock auto-unlocks and resets failedLoginAttempts on valid login
        admin.setLockedUntil(OffsetDateTime.now().minusMinutes(1));
        AuthResponse ok = authService.adminLogin(new LoginRequest("admin@newgenbank.local", "Correct@123"));
        assertThat(ok.accessToken()).isNotBlank();
        assertThat(admin.getStatus()).isEqualTo("ACTIVE");
        assertThat(admin.getFailedLoginAttempts()).isZero();
        assertThat(admin.getLockedUntil()).isNull();
    }

    @Test
    @DisplayName("3. Unknown email returns generic 401 without revealing existence")
    void testUnknownEmailGenericError() {
        when(appUserRepository.findByEmailIgnoreCaseForUpdate("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.customerLogin(new LoginRequest("nobody@example.com", "Any@1234")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    @DisplayName("4. Activation invitation stores SHA-256 hash, validates, activates once, and rejects reuse/expiry")
    void testActivationLifecycleAndProductionGuard() {
        Customer customer = new Customer("Jane", "Doe", "jane@example.com", "+1-555-0102", "ACTIVE");
        customer.setId(11L);
        when(customerRepository.findById(11L)).thenReturn(Optional.of(customer));
        when(appUserRepository.findByCustomerId(11L)).thenReturn(Optional.empty());
        when(appUserRepository.existsByEmailIgnoreCase("jane@example.com")).thenReturn(false);
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(inv -> {
            AppUser u = inv.getArgument(0);
            if (u.getId() == null) u.setId(22L);
            return u;
        });
        when(activationTokenRepository.save(any(CustomerActivationToken.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ActivationInvitationResponse invite = authService.createActivationInvitation(11L);
        assertThat(invite.activationToken()).isNotBlank();
        assertThat(invite.activationPath()).contains(invite.activationToken());

        ArgumentCaptor<CustomerActivationToken> tokenCaptor = ArgumentCaptor.forClass(CustomerActivationToken.class);
        verify(activationTokenRepository).save(tokenCaptor.capture());
        CustomerActivationToken storedToken = tokenCaptor.getValue();
        assertThat(storedToken.getTokenHash()).hasSize(64);
        assertThat(storedToken.getTokenHash()).isNotEqualTo(invite.activationToken());

        when(activationTokenRepository.findByTokenHash(storedToken.getTokenHash()))
                .thenReturn(Optional.of(storedToken));
        ActivationValidationResponse validResp = authService.validateActivationToken(invite.activationToken());
        assertThat(validResp.valid()).isTrue();
        assertThat(validResp.email()).isEqualTo("jane@example.com");

        when(activationTokenRepository.findByTokenHashForUpdate(storedToken.getTokenHash()))
                .thenReturn(Optional.of(storedToken));
        authService.activateAccount(new ActivateAccountRequest(invite.activationToken(), "Strong@123"));
        assertThat(storedToken.getUser().getStatus()).isEqualTo("ACTIVE");
        assertThat(storedToken.getUsedAt()).isNotNull();

        // Reuse rejected with 409 Conflict
        assertThatThrownBy(() -> authService.activateAccount(
                new ActivateAccountRequest(invite.activationToken(), "Another@123")))
                .isInstanceOf(ConflictException.class);

        // Expired token rejected
        storedToken.setUsedAt(null);
        storedToken.setExpiresAt(OffsetDateTime.now().minusMinutes(5));
        assertThatThrownBy(() -> authService.activateAccount(
                new ActivateAccountRequest(invite.activationToken(), "Strong@123")))
                .isInstanceOf(InvalidRequestException.class);

        // Production mode never exposes raw activation token
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        AuthService prodAuthService = new AuthService(
                authPersistenceService, appUserRepository, customerRepository, accountRepository,
                activationTokenRepository, revokedJwtRepository, jwtService, passwordEncoder,
                emailDeliveryService, prodEnv, 15L, false, false, "http://localhost:5173");

        assertThatThrownBy(() -> prodAuthService.createActivationInvitation(11L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Email delivery is not configured");
    }

    @Test
    @DisplayName("5. Logout revokes JWT jti idempotently and CustomerService synchronizes email updates")
    void testLogoutAndCustomerEmailSync() {
        AppUser user = new AppUser("sync@example.com", "ADMIN", null, "ACTIVE");
        user.setId(5L);
        String jwt = jwtService.generateAccessToken(user);

        when(revokedJwtRepository.existsByJti(any())).thenReturn(false).thenReturn(true);
        authService.logout("Bearer " + jwt);
        authService.logout("Bearer " + jwt);
        verify(revokedJwtRepository, times(1)).save(any(RevokedJwt.class));

        // Customer email sync
        Customer customer = new Customer("Old", "Name", "old@example.com", "+1-555-0100", "ACTIVE");
        customer.setId(77L);
        AppUser linkedUser = new AppUser("old@example.com", "CUSTOMER", customer, "ACTIVE");
        linkedUser.setId(88L);

        when(customerRepository.findById(77L)).thenReturn(Optional.of(customer));
        when(customerRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(appUserRepository.findByEmailIgnoreCase("new@example.com")).thenReturn(Optional.empty());
        when(customerRepository.save(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));
        when(appUserRepository.findByCustomerId(77L)).thenReturn(Optional.of(linkedUser));

        CustomerService customerService = new CustomerService(customerRepository, appUserRepository);
        customerService.updateCustomer(77L, new CustomerRequest("Old", "Name", "  NEW@Example.COM ", "+1-555-0100"));

        assertThat(customer.getEmail()).isEqualTo("new@example.com");
        assertThat(linkedUser.getEmail()).isEqualTo("new@example.com");
        verify(appUserRepository).save(linkedUser);

        // Duplicate email conflict with another AppUser
        AppUser otherUser = new AppUser("taken@example.com", "ADMIN", null, "ACTIVE");
        otherUser.setId(99L);
        when(customerRepository.findByEmail("taken@example.com")).thenReturn(Optional.empty());
        when(appUserRepository.findByEmailIgnoreCase("taken@example.com")).thenReturn(Optional.of(otherUser));

        assertThatThrownBy(() -> customerService.updateCustomer(
                77L, new CustomerRequest("Old", "Name", "taken@example.com", "+1-555-0100")))
                .isInstanceOf(DuplicateEmailException.class);
    }

    @Test
    @DisplayName("6. Activation email delivery hides raw token in response and builds frontend URL")
    void testActivationEmailSentWithoutExposingToken() {
        AuthService emailEnabledService = new AuthService(
                authPersistenceService,
                appUserRepository,
                customerRepository,
                accountRepository,
                activationTokenRepository,
                revokedJwtRepository,
                jwtService,
                passwordEncoder,
                emailDeliveryService,
                new MockEnvironment(),
                15L,
                false,
                true,
                "http://localhost:5173/"
        );

        Customer customer = new Customer("Priya", "Sharma", "priya@example.com", "+1-555-0202", "ACTIVE");
        customer.setId(30L);
        when(customerRepository.findById(30L)).thenReturn(Optional.of(customer));
        when(appUserRepository.findByCustomerId(30L)).thenReturn(Optional.empty());
        when(appUserRepository.existsByEmailIgnoreCase("priya@example.com")).thenReturn(false);
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(inv -> {
            AppUser u = inv.getArgument(0);
            if (u.getId() == null) u.setId(31L);
            return u;
        });
        when(activationTokenRepository.save(any(CustomerActivationToken.class)))
                .thenAnswer(inv -> {
                    CustomerActivationToken t = inv.getArgument(0);
                    t.setId(901L);
                    return t;
                });

        ActivationInvitationResponse response = emailEnabledService.createActivationInvitation(30L);
        assertThat(response.emailSent()).isTrue();
        assertThat(response.email()).isEqualTo("priya@example.com");
        assertThat(response.activationToken()).isNull();
        assertThat(response.activationPath()).isNull();

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailDeliveryService).sendActivationEmail(
                org.mockito.ArgumentMatchers.eq("priya@example.com"),
                org.mockito.ArgumentMatchers.eq("Priya Sharma"),
                urlCaptor.capture(),
                any(OffsetDateTime.class)
        );
        assertThat(urlCaptor.getValue()).startsWith("http://localhost:5173/customer/activate?token=");
    }

    @Test
    @DisplayName("7. Activation email failure revokes issued token and rejects already-active/missing customer")
    void testActivationEmailFailureRevokesTokenAndRejectsIneligibleCustomers() {
        AuthService emailEnabledService = new AuthService(
                authPersistenceService,
                appUserRepository,
                customerRepository,
                accountRepository,
                activationTokenRepository,
                revokedJwtRepository,
                jwtService,
                passwordEncoder,
                emailDeliveryService,
                new MockEnvironment(),
                15L,
                false,
                true,
                "http://localhost:5173"
        );

        // Missing customer -> 404
        when(customerRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> emailEnabledService.createActivationInvitation(999L))
                .isInstanceOf(ResourceNotFoundException.class);

        // Already active AppUser -> 409 Conflict
        Customer activeCust = new Customer("Active", "User", "active@example.com", "+1-555-0303", "ACTIVE");
        activeCust.setId(40L);
        AppUser activeUser = new AppUser("active@example.com", "CUSTOMER", activeCust, "ACTIVE");
        when(customerRepository.findById(40L)).thenReturn(Optional.of(activeCust));
        when(appUserRepository.findByCustomerId(40L)).thenReturn(Optional.of(activeUser));
        assertThatThrownBy(() -> emailEnabledService.createActivationInvitation(40L))
                .isInstanceOf(ConflictException.class);

        // SMTP failure -> revokes newly issued token
        Customer pendingCust = new Customer("Fail", "Mail", "fail@example.com", "+1-555-0404", "ACTIVE");
        pendingCust.setId(41L);
        when(customerRepository.findById(41L)).thenReturn(Optional.of(pendingCust));
        when(appUserRepository.findByCustomerId(41L)).thenReturn(Optional.empty());
        when(appUserRepository.existsByEmailIgnoreCase("fail@example.com")).thenReturn(false);
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(inv -> {
            AppUser u = inv.getArgument(0);
            if (u.getId() == null) u.setId(42L);
            return u;
        });

        CustomerActivationToken issuedToken = new CustomerActivationToken();
        issuedToken.setId(777L);
        when(activationTokenRepository.save(any(CustomerActivationToken.class)))
                .thenReturn(issuedToken);
        when(activationTokenRepository.findById(777L)).thenReturn(Optional.of(issuedToken));
        org.mockito.Mockito.doThrow(new EmailDeliveryException("SMTP down"))
                .when(emailDeliveryService)
                .sendActivationEmail(any(), any(), any(), any());

        assertThatThrownBy(() -> emailEnabledService.createActivationInvitation(41L))
                .isInstanceOf(EmailDeliveryException.class);
        assertThat(issuedToken.getRevokedAt()).isNotNull();
    }

    @Test
    @DisplayName("8. Validation and activation reject blank, unknown, and revoked tokens")
    void testBlankUnknownAndRevokedActivationTokensRejected() {
        assertThat(authService.validateActivationToken("   ").valid()).isFalse();

        when(activationTokenRepository.findByTokenHash(any())).thenReturn(Optional.empty());
        assertThat(authService.validateActivationToken("unknown-token").valid()).isFalse();

        CustomerActivationToken revokedToken = new CustomerActivationToken();
        revokedToken.setExpiresAt(OffsetDateTime.now().plusHours(12));
        revokedToken.setRevokedAt(OffsetDateTime.now().minusMinutes(1));
        when(activationTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(revokedToken));
        assertThat(authService.validateActivationToken("revoked-token").valid()).isFalse();

        when(activationTokenRepository.findByTokenHashForUpdate(any())).thenReturn(Optional.of(revokedToken));
        assertThatThrownBy(() -> authService.activateAccount(
                new ActivateAccountRequest("revoked-token", "Strong@123")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Invalid or expired activation token");
    }

    @Test
    @DisplayName("9. Customer login enforces CUSTOMER role, active status, and returns /me profile")
    void testCustomerLoginRoleMismatchAndProfile() {
        // ADMIN attempting customerLogin -> 401
        AppUser admin = new AppUser("admin@newgenbank.local", "ADMIN", null, "ACTIVE");
        admin.setId(1L);
        admin.setPasswordHash(passwordEncoder.encode("AdminPass@123"));
        when(appUserRepository.findByEmailIgnoreCaseForUpdate("admin@newgenbank.local"))
                .thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> authService.customerLogin(
                new LoginRequest("admin@newgenbank.local", "AdminPass@123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");

        // CUSTOMER attempting adminLogin -> 401
        Customer customer = new Customer("Neha", "Verma", "neha@example.com", "+1-555-0606", "ACTIVE");
        customer.setId(60L);
        AppUser customerUser = new AppUser("neha@example.com", "CUSTOMER", customer, "ACTIVE");
        customerUser.setId(61L);
        customerUser.setPasswordHash(passwordEncoder.encode("CustPass@123"));
        when(appUserRepository.findByEmailIgnoreCaseForUpdate("neha@example.com"))
                .thenReturn(Optional.of(customerUser));

        assertThatThrownBy(() -> authService.adminLogin(
                new LoginRequest("neha@example.com", "CustPass@123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");

        // PENDING_ACTIVATION customer attempting customerLogin -> 401
        AppUser pendingUser = new AppUser("pending@example.com", "CUSTOMER", customer, "PENDING_ACTIVATION");
        pendingUser.setId(62L);
        when(appUserRepository.findByEmailIgnoreCaseForUpdate("pending@example.com"))
                .thenReturn(Optional.of(pendingUser));

        assertThatThrownBy(() -> authService.customerLogin(
                new LoginRequest("pending@example.com", "CustPass@123")))
                .isInstanceOf(UnauthorizedException.class);

        // INACTIVE customer entity attempting customerLogin -> 401
        Customer inactiveCust = new Customer("Old", "Cust", "inactive@example.com", "+1-555-0707", "INACTIVE");
        inactiveCust.setId(63L);
        AppUser inactiveCustUser = new AppUser("inactive@example.com", "CUSTOMER", inactiveCust, "ACTIVE");
        inactiveCustUser.setId(64L);
        inactiveCustUser.setPasswordHash(passwordEncoder.encode("CustPass@123"));
        when(appUserRepository.findByEmailIgnoreCaseForUpdate("inactive@example.com"))
                .thenReturn(Optional.of(inactiveCustUser));

        assertThatThrownBy(() -> authService.customerLogin(
                new LoginRequest("inactive@example.com", "CustPass@123")))
                .isInstanceOf(UnauthorizedException.class);

        // Active customer /me returns customer details
        when(appUserRepository.findById(61L)).thenReturn(Optional.of(customerUser));
        when(accountRepository.findByCustomerId(60L)).thenReturn(List.of());
        var me = authService.getCurrentUser(new com.newgen.banking.security.AuthenticatedUserPrincipal(61L, 60L, "CUSTOMER"));
        assertThat(me.role()).isEqualTo("CUSTOMER");
        assertThat(me.customerId()).isEqualTo(60L);
        assertThat(me.firstName()).isEqualTo("Neha");
        assertThat(me.lastName()).isEqualTo("Verma");
        assertThat(me.accountCount()).isZero();
    }
}
