package com.newgen.banking.security;

import com.newgen.banking.model.Account;
import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.Customer;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import com.newgen.banking.repository.CustomerRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class SecurityOwnershipIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private BankTransactionRepository bankTransactionRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    private Customer customerA;
    private Customer customerB;
    private Account accountA;
    private Account accountB;
    private BankTransaction txB;
    private AppUser adminUser;
    private AppUser userA;
    private String adminToken;
    private String customerAToken;

    @BeforeEach
    void setUpFixtures() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        customerA = customerRepository.save(
                new Customer("Alice", "Owner", "alice." + suffix + "@example.com", "+1-555-1001", "ACTIVE"));
        customerB = customerRepository.save(
                new Customer("Bob", "Other", "bob." + suffix + "@example.com", "+1-555-1002", "ACTIVE"));

        accountA = accountRepository.save(
                new Account(customerA, "ACCT-CHK-" + suffix + "1", "CHECKING", new BigDecimal("500.00"), "USD", "ACTIVE"));
        accountB = accountRepository.save(
                new Account(customerB, "ACCT-SAV-" + suffix + "2", "SAVINGS", new BigDecimal("900.00"), "USD", "ACTIVE"));

        txB = new BankTransaction();
        txB.setTransactionReference("TXN-OWN-" + suffix);
        txB.setTargetAccount(accountB);
        txB.setTransactionType("DEPOSIT");
        txB.setAmount(new BigDecimal("100.00"));
        txB.setCurrency("USD");
        txB.setStatus("SUCCESS");
        txB.setDescription("Bob deposit");
        txB.setCreatedAt(OffsetDateTime.now());
        txB = bankTransactionRepository.save(txB);

        adminUser = new AppUser("admin." + suffix + "@example.com", "ADMIN", null, "ACTIVE");
        adminUser.setPasswordHash(passwordEncoder.encode("AdminPass123!"));
        adminUser = appUserRepository.save(adminUser);

        userA = new AppUser(customerA.getEmail(), "CUSTOMER", customerA, "ACTIVE");
        userA.setPasswordHash(passwordEncoder.encode("CustPass123!"));
        userA = appUserRepository.save(userA);

        adminToken = jwtService.generateAccessToken(adminUser);
        customerAToken = jwtService.generateAccessToken(userA);
    }

    @AfterEach
    void cleanupFixtures() {
        if (txB != null && txB.getId() != null) {
            bankTransactionRepository.deleteById(txB.getId());
        }
        if (accountA != null && accountA.getId() != null) {
            accountRepository.deleteById(accountA.getId());
        }
        if (accountB != null && accountB.getId() != null) {
            accountRepository.deleteById(accountB.getId());
        }
        if (userA != null && userA.getId() != null) {
            appUserRepository.deleteById(userA.getId());
        }
        if (adminUser != null && adminUser.getId() != null) {
            appUserRepository.deleteById(adminUser.getId());
        }
        if (customerA != null && customerA.getId() != null) {
            customerRepository.deleteById(customerA.getId());
        }
        if (customerB != null && customerB.getId() != null) {
            customerRepository.deleteById(customerB.getId());
        }
    }

    @Test
    @DisplayName("Customer can access own profile, accounts, and account transactions")
    void testCustomerAccessOwnDataSucceeds() throws Exception {
        mockMvc.perform(get("/api/customers/" + customerA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customerA.getId()));

        mockMvc.perform(get("/api/customers/me/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(accountA.getId()));

        mockMvc.perform(get("/api/accounts/" + accountA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(accountA.getId()));

        mockMvc.perform(get("/api/accounts/" + accountA.getId() + "/transactions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        // Customer with zero accounts receives 200 OK with empty list
        Customer zeroCust = customerRepository.save(
                new Customer("Zero", "Account", "zero." + UUID.randomUUID().toString().substring(0, 8) + "@example.com", "+1-555-9999", "ACTIVE"));
        AppUser zeroUser = new AppUser(zeroCust.getEmail(), "CUSTOMER", zeroCust, "ACTIVE");
        zeroUser.setPasswordHash(passwordEncoder.encode("CustPass123!"));
        zeroUser = appUserRepository.save(zeroUser);
        String zeroToken = jwtService.generateAccessToken(zeroUser);
        try {
            mockMvc.perform(get("/api/customers/me/accounts")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + zeroToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(0));
        } finally {
            appUserRepository.deleteById(zeroUser.getId());
            customerRepository.deleteById(zeroCust.getId());
        }
    }

    @Test
    @DisplayName("Customer attempting to access another customer's profile, account, or transactions receives 403")
    void testCustomerCrossTenantAccessForbidden() throws Exception {
        mockMvc.perform(get("/api/customers/" + customerB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/customers/" + customerB.getId() + "/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/accounts/" + accountB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/accounts/" + accountB.getId() + "/transactions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/accounts/" + accountB.getId() + "/transactions?transactionType=DEPOSIT")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/transactions/" + txB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/transactions/reference/" + txB.getTransactionReference())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Customer attempting admin-only endpoints receives 403 and unauthenticated receives 401")
    void testAdminOnlyAndUnauthenticatedAccess() throws Exception {
        mockMvc.perform(get("/api/customers/search"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/accounts"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/customers/search")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"X","lastName":"Y","email":"xy@example.com","phone":"123"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/customers/" + customerA.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"X","lastName":"Y","email":"xy@example.com","phone":"123"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin can access customer search, any customer's data, and any transaction")
    void testAdminAccessPreserved() throws Exception {
        mockMvc.perform(get("/api/customers/search?search=" + customerB.getEmail())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(customerB.getId()));

        mockMvc.perform(get("/api/accounts?search=" + accountB.getAccountNumber())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(accountB.getId()))
                .andExpect(jsonPath("$.content[0].customerName").value("Bob Other"));

        mockMvc.perform(get("/api/accounts/" + accountB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(accountB.getId()));

        mockMvc.perform(get("/api/transactions/" + txB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(txB.getId()));
    }
}
