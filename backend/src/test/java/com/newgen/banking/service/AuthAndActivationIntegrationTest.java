package com.newgen.banking.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.Customer;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.CustomerActivationTokenRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.repository.RevokedJwtRepository;
import com.newgen.banking.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class AuthAndActivationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerActivationTokenRepository activationTokenRepository;

    @Autowired
    private RevokedJwtRepository revokedJwtRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> createdJtis = new ArrayList<>();
    private final List<Long> createdAccountIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdCustomerIds = new ArrayList<>();

    @AfterEach
    void cleanupAuthRecords() {
        try {
            for (String jti : createdJtis) {
                revokedJwtRepository.deleteById(jti);
            }
            for (Long accountId : createdAccountIds) {
                accountRepository.deleteById(accountId);
            }
            for (Long customerId : createdCustomerIds) {
                appUserRepository.findByCustomerId(customerId).ifPresent(u -> {
                    jdbcTemplate.update("DELETE FROM customer_activation_token WHERE user_id = ?", u.getId());
                    appUserRepository.deleteById(u.getId());
                });
            }
            for (Long userId : createdUserIds) {
                if (appUserRepository.existsById(userId)) {
                    jdbcTemplate.update("DELETE FROM customer_activation_token WHERE user_id = ?", userId);
                    appUserRepository.deleteById(userId);
                }
            }
            for (Long customerId : createdCustomerIds) {
                customerRepository.deleteById(customerId);
            }
        } finally {
            createdJtis.clear();
            createdAccountIds.clear();
            createdUserIds.clear();
            createdCustomerIds.clear();
        }
    }

    @Test
    @DisplayName("1. Full customer invitation, activation, zero-account login, /me, and logout JWT revocation")
    void testInvitationActivationZeroAccountLoginMeAndLogout() throws Exception {
        AppUser admin = createTemporaryAdmin("Active@123");
        String adminJwt = loginAndExtractToken("/api/auth/admin/login", admin.getEmail(), "Active@123");

        Customer customer = createTemporaryCustomer();
        String inviteUrl = "/api/admin/customers/" + customer.getId() + "/activation";

        // Customer cannot invite -> 403
        // Admin invites -> 201 with raw token (non-prod)
        MvcResult inviteResult = mockMvc.perform(post(inviteUrl)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(customer.getId()))
                .andExpect(jsonPath("$.status").value("PENDING_ACTIVATION"))
                .andExpect(jsonPath("$.activationToken").isNotEmpty())
                .andReturn();

        JsonNode inviteJson = objectMapper.readTree(inviteResult.getResponse().getContentAsString());
        String firstToken = inviteJson.get("activationToken").asText();

        // Re-issue invitation revokes previous token
        MvcResult secondInvite = mockMvc.perform(post(inviteUrl)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        String activeToken = objectMapper.readTree(secondInvite.getResponse().getContentAsString())
                .get("activationToken").asText();

        // Superseded token is invalid
        mockMvc.perform(get("/api/auth/activation/validate").param("token", firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false));

        // Active token is valid
        mockMvc.perform(get("/api/auth/activation/validate").param("token", activeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.email").value(customer.getEmail()));

        // Concurrent activation attempts: exactly one 200, one 409
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            String activatePayload = "{\"token\":\"" + activeToken + "\",\"password\":\"CustPass@123\"}";
            Callable<Integer> activateCall = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/auth/activate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(activatePayload))
                        .andReturn().getResponse().getStatus();
            };
            Future<Integer> f1 = pool.submit(activateCall);
            Future<Integer> f2 = pool.submit(activateCall);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = List.of(f1.get(15, TimeUnit.SECONDS), f2.get(15, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }

        // Customer logs in with zero bank accounts -> 200 with accountCount = 0
        MvcResult loginResult = mockMvc.perform(post("/api/auth/customer/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + customer.getEmail() + "\",\"password\":\"CustPass@123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.customerId").value(customer.getId()))
                .andExpect(jsonPath("$.accountCount").value(0))
                .andReturn();
        String customerJwt = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken").asText();
        createdJtis.add(jwtService.extractJti(jwtService.parseAndValidate(customerJwt)));

        // Unauthenticated /me -> 401
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        // Authenticated /me -> 200
        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(customer.getEmail()))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accountCount").value(0));

        // Customer cannot call ADMIN invitation endpoint -> 403
        mockMvc.perform(post(inviteUrl)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerJwt))
                .andExpect(status().isForbidden());

        // Logout revokes JWT; subsequent /me returns 401
        mockMvc.perform(post("/api/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerJwt))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerJwt))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("2. Five failed logins lock account in PostgreSQL and Admin customer email update syncs AppUser")
    void testLockoutInPostgresAndCustomerEmailSync() throws Exception {
        AppUser admin = createTemporaryAdmin("Admin@1234");
        String adminJwt = loginAndExtractToken("/api/auth/admin/login", admin.getEmail(), "Admin@1234");

        Customer customer = createTemporaryCustomer();
        AppUser custUser = new AppUser(customer.getEmail(), "CUSTOMER", customer, "ACTIVE");
        custUser.setPasswordHash(passwordEncoder.encode("Secret@1234"));
        appUserRepository.save(custUser);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/customer/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + customer.getEmail() + "\",\"password\":\"Wrong@999\"}"))
                    .andExpect(status().isUnauthorized());
        }

        AppUser locked = appUserRepository.findByCustomerId(customer.getId()).orElseThrow();
        assertThat(locked.getStatus()).isEqualTo("LOCKED");
        assertThat(locked.getFailedLoginAttempts()).isEqualTo(5);

        // Correct password still rejected while locked
        mockMvc.perform(post("/api/auth/customer/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + customer.getEmail() + "\",\"password\":\"Secret@1234\"}"))
                .andExpect(status().isUnauthorized());

        // Admin updates customer email -> AppUser email syncs
        String updatedEmail = "synced-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        mockMvc.perform(put("/api/customers/" + customer.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Alex\",\"lastName\":\"Morgan\",\"email\":\""
                                + updatedEmail + "\",\"phone\":\"+1-555-0199\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(updatedEmail));

        AppUser syncedUser = appUserRepository.findByCustomerId(customer.getId()).orElseThrow();
        assertThat(syncedUser.getEmail()).isEqualTo(updatedEmail);
    }

    private String loginAndExtractToken(String endpoint, String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post(endpoint)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
        createdJtis.add(jwtService.extractJti(jwtService.parseAndValidate(token)));
        return token;
    }

    private AppUser createTemporaryAdmin(String rawPassword) {
        String email = "int-admin-" + UUID.randomUUID().toString().substring(0, 8) + "@newgenbank.local";
        AppUser admin = new AppUser(email, "ADMIN", null, "ACTIVE");
        admin.setPasswordHash(passwordEncoder.encode(rawPassword));
        AppUser saved = appUserRepository.save(admin);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private Customer createTemporaryCustomer() {
        String email = "int-cust-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        Customer saved = customerRepository.save(
                new Customer("Alex", "Morgan", email, "+1-555-0199", "ACTIVE"));
        createdCustomerIds.add(saved.getId());
        return saved;
    }
}
