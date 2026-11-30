package com.newgen.banking.security;

import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.RevokedJwt;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.repository.RevokedJwtRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class SecurityConfigIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JwtProperties jwtProperties;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private RevokedJwtRepository revokedJwtRepository;

    private final List<String> createdRevokedJtis = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdCustomerIds = new ArrayList<>();

    @AfterEach
    void cleanupTestSecurityRecords() {
        try {
            for (String jti : createdRevokedJtis) {
                revokedJwtRepository.deleteById(jti);
            }
            for (Long userId : createdUserIds) {
                appUserRepository.deleteById(userId);
            }
            for (Long customerId : createdCustomerIds) {
                customerRepository.deleteById(customerId);
            }
        } finally {
            createdRevokedJtis.clear();
            createdUserIds.clear();
            createdCustomerIds.clear();
        }
    }

    @Test
    @DisplayName("1. Public health endpoint is accessible without authentication")
    void testPublicHealthEndpointAccessible() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("2. Unauthenticated protected API requests return 401 JSON ErrorResponse")
    void testUnauthenticatedRequestReturns401() throws Exception {
        mockMvc.perform(get("/api/customers/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication is required to access this resource"));

        mockMvc.perform(post("/api/transactions/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\": 1, \"amount\": 10.00}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("3. Invalid and expired JWTs return 401")
    void testInvalidAndExpiredJwtReturn401() throws Exception {
        mockMvc.perform(get("/api/customers/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        AppUser admin = createTemporaryAdmin("ACTIVE", 0L);
        SecretKey key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(jwtProperties.getSecret().trim()));
        String expiredJwt = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(String.valueOf(admin.getId()))
                .claim("uid", admin.getId())
                .claim("role", "ADMIN")
                .claim("ver", admin.getTokenVersion())
                .issuedAt(Date.from(Instant.now().minusSeconds(120)))
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        mockMvc.perform(get("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredJwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("4. Revoked JWT returns 401")
    void testRevokedJwtReturns401() throws Exception {
        AppUser admin = createTemporaryAdmin("ACTIVE", 0L);
        String token = jwtService.generateAccessToken(admin);
        String jti = jwtService.extractJti(jwtService.parseAndValidate(token));

        revokedJwtRepository.save(new RevokedJwt(jti, OffsetDateTime.now().plusHours(1)));
        createdRevokedJtis.add(jti);

        mockMvc.perform(get("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("5. Inactive, locked, disabled, and token-version-mismatched tokens return 401")
    void testNonActiveAndStaleVersionTokensReturn401() throws Exception {
        AppUser pending = createTemporaryCustomerUser("PENDING_ACTIVATION", 0L);
        AppUser locked = createTemporaryCustomerUser("LOCKED", 0L);
        AppUser disabled = createTemporaryCustomerUser("DISABLED", 0L);

        String pendingToken = jwtService.generateAccessToken(pending);
        String lockedToken = jwtService.generateAccessToken(locked);
        String disabledToken = jwtService.generateAccessToken(disabled);

        mockMvc.perform(get("/api/customers/" + pending.getCustomer().getId() + "/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + pendingToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/customers/" + locked.getCustomer().getId() + "/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + lockedToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/customers/" + disabled.getCustomer().getId() + "/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + disabledToken))
                .andExpect(status().isUnauthorized());

        AppUser active = createTemporaryCustomerUser("ACTIVE", 0L);
        String staleToken = jwtService.generateAccessToken(active);
        active.setTokenVersion(1L);
        appUserRepository.save(active);

        mockMvc.perform(get("/api/customers/" + active.getCustomer().getId() + "/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + staleToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("6. Role-based authorization enforces ADMIN vs CUSTOMER permissions and returns 403")
    void testRoleBasedAuthorizationAnd403() throws Exception {
        AppUser admin = createTemporaryAdmin("ACTIVE", 0L);
        AppUser customerUser = createTemporaryCustomerUser("ACTIVE", 0L);

        String adminToken = jwtService.generateAccessToken(admin);
        String customerToken = jwtService.generateAccessToken(customerUser);

        // ADMIN can access ADMIN-only endpoints
        mockMvc.perform(get("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        // CUSTOMER cannot access ADMIN-only endpoints -> 403 Forbidden
        mockMvc.perform(get("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("You do not have permission to access this resource"));

        mockMvc.perform(post("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"A\",\"lastName\":\"B\",\"email\":\"a@b.com\",\"phone\":\"1234567\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        // CUSTOMER can access permitted customer endpoint
        mockMvc.perform(get("/api/customers/" + customerUser.getCustomer().getId() + "/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("7. CORS preflight succeeds and security session remains stateless")
    void testCorsPreflightAndStatelessSession() throws Exception {
        mockMvc.perform(options("/api/transactions/deposit")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));

        AppUser admin = createTemporaryAdmin("ACTIVE", 0L);
        String adminToken = jwtService.generateAccessToken(admin);
        MvcResult result = mockMvc.perform(get("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(passwordEncoder.matches("TestPass@123", admin.getPasswordHash())).isTrue();
    }

    private AppUser createTemporaryAdmin(String status, long tokenVersion) {
        String email = "sec-admin-" + UUID.randomUUID().toString().substring(0, 8) + "@newgenbank.local";
        AppUser admin = new AppUser(email, "ADMIN", null, status);
        admin.setPasswordHash(passwordEncoder.encode("TestPass@123"));
        admin.setTokenVersion(tokenVersion);
        AppUser saved = appUserRepository.save(admin);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private AppUser createTemporaryCustomerUser(String status, long tokenVersion) {
        String token = UUID.randomUUID().toString().substring(0, 8);
        String email = "sec-cust-" + token + "@example.com";
        Customer customer = customerRepository.save(
                new Customer("Sec", "User", email, "+1-555-0199", "ACTIVE"));
        createdCustomerIds.add(customer.getId());

        AppUser user = new AppUser(email, "CUSTOMER", customer, status);
        if ("ACTIVE".equals(status)) {
            user.setPasswordHash(passwordEncoder.encode("TestPass@123"));
        }
        user.setTokenVersion(tokenVersion);
        AppUser saved = appUserRepository.save(user);
        createdUserIds.add(saved.getId());
        return saved;
    }
}
