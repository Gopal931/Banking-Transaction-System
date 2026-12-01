package com.newgen.banking.service;

import com.newgen.banking.dto.ActivateAccountRequest;
import com.newgen.banking.dto.ActivationInvitationResponse;
import com.newgen.banking.dto.ActivationValidationResponse;
import com.newgen.banking.dto.AuthResponse;
import com.newgen.banking.dto.AuthenticatedUserResponse;
import com.newgen.banking.dto.LoginRequest;
import com.newgen.banking.exception.ConflictException;
import com.newgen.banking.exception.EmailDeliveryException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.UnauthorizedException;
import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.CustomerActivationToken;
import com.newgen.banking.model.RevokedJwt;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.CustomerActivationTokenRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.repository.RevokedJwtRepository;
import com.newgen.banking.security.AuthenticatedUserPrincipal;
import com.newgen.banking.security.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Orchestrates Admin/Customer login, account activation invitations, password setup,
 * current-user retrieval, and JWT logout revocation.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final String INVALID_CREDENTIALS_MSG = "Invalid email or password";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final int ACTIVATION_TOKEN_BYTES = 32;
    private static final long ACTIVATION_EXPIRY_HOURS = 24L;

    private final SecureRandom secureRandom = new SecureRandom();

    private final AuthPersistenceService authPersistenceService;
    private final AppUserRepository appUserRepository;
    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final CustomerActivationTokenRepository activationTokenRepository;
    private final RevokedJwtRepository revokedJwtRepository;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final EmailDeliveryService emailDeliveryService;
    private final Environment environment;
    private final long lockDurationMinutes;
    private final boolean exposeActivationToken;
    private final boolean emailDeliveryConfigured;
    private final String frontendBaseUrl;

    public AuthService(
            AuthPersistenceService authPersistenceService,
            AppUserRepository appUserRepository,
            CustomerRepository customerRepository,
            AccountRepository accountRepository,
            CustomerActivationTokenRepository activationTokenRepository,
            RevokedJwtRepository revokedJwtRepository,
            JwtService jwtService,
            PasswordEncoder passwordEncoder,
            EmailDeliveryService emailDeliveryService,
            Environment environment,
            @Value("${app.auth.lock-duration-minutes:15}") long lockDurationMinutes,
            @Value("${app.auth.expose-activation-token:false}") boolean exposeActivationToken,
            @Value("${app.auth.email-delivery-configured:true}") boolean emailDeliveryConfigured,
            @Value("${app.mail.frontend-base-url:http://localhost:5173}") String frontendBaseUrl) {
        this.authPersistenceService = authPersistenceService;
        this.appUserRepository = appUserRepository;
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.activationTokenRepository = activationTokenRepository;
        this.revokedJwtRepository = revokedJwtRepository;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.emailDeliveryService = emailDeliveryService;
        this.environment = environment;
        this.lockDurationMinutes = lockDurationMinutes;
        this.exposeActivationToken = exposeActivationToken;
        this.emailDeliveryConfigured = emailDeliveryConfigured;
        this.frontendBaseUrl = stripTrailingSlash(frontendBaseUrl);
    }

    public AuthResponse adminLogin(LoginRequest request) {
        return loginWithRole(request, "ADMIN");
    }

    public AuthResponse customerLogin(LoginRequest request) {
        return loginWithRole(request, "CUSTOMER");
    }

    private AuthResponse loginWithRole(LoginRequest request, String expectedRole) {
        AuthPersistenceService.LoginAttemptOutcome outcome =
                authPersistenceService.verifyAndRecordLoginAttempt(
                        request.getEmail(), request.getPassword(), expectedRole, lockDurationMinutes);

        if (!outcome.authenticated()) {
            throw new UnauthorizedException(INVALID_CREDENTIALS_MSG);
        }

        AppUser user = outcome.user();
        String accessToken = jwtService.generateAccessToken(user);
        log.info("Authenticated {} login userId={}", expectedRole, user.getId());

        return new AuthResponse(
                accessToken,
                "Bearer",
                jwtService.getExpirationSeconds(),
                user.getId(),
                outcome.customerId(),
                user.getEmail(),
                user.getRole(),
                outcome.accountCount()
        );
    }

    public ActivationInvitationResponse createActivationInvitation(Long customerId) {
        boolean isProdProfile = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        boolean allowTokenExposure = exposeActivationToken && !isProdProfile;
        if (!allowTokenExposure && !emailDeliveryConfigured) {
            throw new IllegalStateException(
                    "Email delivery is not configured for activation invitations");
        }

        String rawToken = generateSecureToken();
        String tokenHash = sha256Hex(rawToken);

        // Commit DB token issuance before performing outbound SMTP I/O so no DB locks are held
        AuthPersistenceService.PreparedActivationInvitation prepared =
                authPersistenceService.prepareActivationInvitation(customerId, tokenHash, ACTIVATION_EXPIRY_HOURS);

        String activationPath = "/customer/activate?token=" + rawToken;
        String activationUrl = frontendBaseUrl + activationPath;

        boolean emailSent = false;
        if (emailDeliveryConfigured) {
            try {
                emailDeliveryService.sendActivationEmail(
                        prepared.email(),
                        prepared.customerName(),
                        activationUrl,
                        prepared.expiresAt()
                );
                emailSent = true;
            } catch (EmailDeliveryException ex) {
                authPersistenceService.revokeActivationTokenOnDeliveryFailure(prepared.tokenId());
                throw ex;
            }
        }

        log.info("Issued customer activation invitation customerId={} userId={} emailSent={}",
                prepared.customerId(), prepared.userId(), emailSent);

        String exposedToken = allowTokenExposure ? rawToken : null;
        String exposedPath = allowTokenExposure ? activationPath : null;
        String responseMessage = emailSent
                ? "Activation invitation email sent to " + prepared.email()
                : "Activation invitation generated";

        return new ActivationInvitationResponse(
                prepared.customerId(),
                prepared.email(),
                prepared.status(),
                prepared.expiresAt(),
                emailSent,
                responseMessage,
                exposedToken,
                exposedPath
        );
    }

    private String stripTrailingSlash(String url) {
        if (url == null || url.isBlank()) {
            return "http://localhost:5173";
        }
        String trimmed = url.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    @Transactional(readOnly = true)
    public ActivationValidationResponse validateActivationToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return new ActivationValidationResponse(false, null, null);
        }
        String tokenHash = sha256Hex(rawToken.trim());
        Optional<CustomerActivationToken> maybeToken = activationTokenRepository.findByTokenHash(tokenHash);
        if (maybeToken.isEmpty()) {
            return new ActivationValidationResponse(false, null, null);
        }
        CustomerActivationToken token = maybeToken.get();
        OffsetDateTime now = OffsetDateTime.now();
        if (!token.isUsable(now)) {
            return new ActivationValidationResponse(false, null, null);
        }
        return new ActivationValidationResponse(true, token.getUser().getEmail(), token.getExpiresAt());
    }

    @Transactional
    public void activateAccount(ActivateAccountRequest request) {
        String tokenHash = sha256Hex(request.getToken().trim());
        CustomerActivationToken token = activationTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new InvalidRequestException("Invalid or expired activation token"));

        if (token.getUsedAt() != null) {
            throw new ConflictException("Activation token has already been used");
        }

        OffsetDateTime now = OffsetDateTime.now();
        if (token.getRevokedAt() != null || !token.getExpiresAt().isAfter(now)) {
            throw new InvalidRequestException("Invalid or expired activation token");
        }

        AppUser user = token.getUser();
        if ("DISABLED".equals(user.getStatus())) {
            throw new ConflictException("User account is disabled");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setStatus("ACTIVE");
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        appUserRepository.save(user);

        token.setUsedAt(now);
        activationTokenRepository.save(token);

        log.info("Activated customer online banking userId={}", user.getId());
    }

    @Transactional(readOnly = true)
    public AuthenticatedUserResponse getCurrentUser(AuthenticatedUserPrincipal principal) {
        if (principal == null) {
            throw new UnauthorizedException("Authentication is required");
        }
        AppUser user = appUserRepository.findById(principal.getUserId())
                .orElseThrow(() -> new UnauthorizedException("Authenticated user not found"));

        Customer customer = user.getCustomer();
        Long customerId = customer != null ? customer.getId() : null;
        String firstName = customer != null ? customer.getFirstName() : "System";
        String lastName = customer != null ? customer.getLastName() : "Administrator";
        Integer accountCount = customerId != null ? accountRepository.findByCustomerId(customerId).size() : null;

        return new AuthenticatedUserResponse(
                user.getId(),
                customerId,
                user.getEmail(),
                firstName,
                lastName,
                user.getRole(),
                accountCount
        );
    }

    @Transactional
    public void logout(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            throw new UnauthorizedException("Bearer token is required for logout");
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new UnauthorizedException("Bearer token is required for logout");
        }

        final Claims claims;
        try {
            claims = jwtService.parseAndValidate(token);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid or expired token");
        }

        String jti = jwtService.extractJti(claims);
        Long userId = jwtService.extractUserId(claims);
        OffsetDateTime expiresAt = claims.getExpiration().toInstant().atOffset(ZoneOffset.UTC);

        if (!revokedJwtRepository.existsByJti(jti)) {
            revokedJwtRepository.save(new RevokedJwt(jti, expiresAt));
            log.info("Revoked JWT on logout userId={}", userId);
        }
    }

    private String generateSecureToken() {
        byte[] bytes = new byte[ACTIVATION_TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", ex);
        }
    }
}
