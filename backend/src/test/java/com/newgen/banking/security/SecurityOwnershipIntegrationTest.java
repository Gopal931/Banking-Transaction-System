package com.newgen.banking.security;

import com.newgen.banking.model.Account;
import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.BankTransaction;
import com.newgen.banking.model.Customer;
import com.newgen.banking.model.TransactionAudit;
import com.newgen.banking.repository.AccountRepository;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.BankTransactionRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.repository.TransactionAuditRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    private TransactionAuditRepository transactionAuditRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
        List<Long> testAccountIds = new ArrayList<>();
        if (accountA != null && accountA.getId() != null) {
            testAccountIds.add(accountA.getId());
        }
        if (accountB != null && accountB.getId() != null) {
            testAccountIds.add(accountB.getId());
        }

        // 1. Delete failed_transaction records referencing test-owned accounts
        for (Long accountId : testAccountIds) {
            jdbcTemplate.update(
                    "DELETE FROM failed_transaction WHERE source_account_id = ? OR target_account_id = ?",
                    accountId, accountId);
        }

        // 2. Delete transaction_audit records referencing test-owned accounts or transactions
        for (Long accountId : testAccountIds) {
            List<TransactionAudit> audits = transactionAuditRepository.findByAccountId(accountId);
            if (!audits.isEmpty()) {
                transactionAuditRepository.deleteAll(audits);
            }
        }
        if (txB != null && txB.getId() != null) {
            List<TransactionAudit> txBAudits = transactionAuditRepository.findByTransactionId(txB.getId());
            if (!txBAudits.isEmpty()) {
                transactionAuditRepository.deleteAll(txBAudits);
            }
        }

        // 3. Delete all bank_transaction records referencing test-owned accounts (including txB)
        Map<Long, BankTransaction> distinctTransactions = new LinkedHashMap<>();
        for (Long accountId : testAccountIds) {
            List<BankTransaction> txs = bankTransactionRepository
                    .findByAccountId(accountId, Pageable.unpaged())
                    .getContent();
            for (BankTransaction tx : txs) {
                distinctTransactions.put(tx.getId(), tx);
            }
        }
        if (txB != null && txB.getId() != null) {
            distinctTransactions.putIfAbsent(txB.getId(), txB);
        }
        if (!distinctTransactions.isEmpty()) {
            bankTransactionRepository.deleteAll(distinctTransactions.values());
        }

        // 4. Delete test-owned accounts
        for (Long accountId : testAccountIds) {
            accountRepository.deleteById(accountId);
        }

        // 5. Delete test-owned app users
        if (userA != null && userA.getId() != null) {
            appUserRepository.deleteById(userA.getId());
        }
        if (adminUser != null && adminUser.getId() != null) {
            appUserRepository.deleteById(adminUser.getId());
        }

        // 6. Delete test-owned customers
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

        // Cross-tenant deposit/withdraw/transfer mutations -> 403 Forbidden
        mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountId": %d, "amount": 25.00, "description": "Unauthorized deposit"}
                                """.formatted(accountB.getId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/transactions/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountId": %d, "amount": 25.00, "description": "Unauthorized withdraw"}
                                """.formatted(accountB.getId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sourceAccountId": %d, "targetAccountId": %d, "amount": 25.00, "description": "Unauthorized transfer"}
                                """.formatted(accountB.getId(), accountA.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Customer can perform deposit, withdraw, transfer on own account with idempotency")
    void testCustomerOwnAccountTransactionsAndIdempotency() throws Exception {
        String idemKey = "own-dep-" + UUID.randomUUID();
        String depPayload = """
                {"accountId": %d, "amount": 100.00, "description": "Own deposit"}
                """.formatted(accountA.getId());

        mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transactionType").value("DEPOSIT"))
                .andExpect(jsonPath("$.updatedBalance").value(600.00));

        // Replay same idempotency key -> 200 OK without applying deposit twice
        mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionType").value("DEPOSIT"));

        mockMvc.perform(post("/api/transactions/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .header("Idempotency-Key", "own-wd-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountId": %d, "amount": 50.00, "description": "Own withdraw"}
                                """.formatted(accountA.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.updatedBalance").value(550.00));

        mockMvc.perform(post("/api/transactions/transfer")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken)
                        .header("Idempotency-Key", "own-xfer-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sourceAccountId": %d, "targetAccountId": %d, "amount": 50.00, "description": "Own transfer"}
                                """.formatted(accountA.getId(), accountB.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.updatedBalance").value(500.00));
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

    @Test
    @DisplayName("Admin can search all transactions while customer and unauthenticated callers are rejected")
    void testAdminTransactionSearchAccessAndCustomerRejection() throws Exception {
        mockMvc.perform(get("/api/transactions"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/transactions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/transactions?search=" + txB.getTransactionReference() + "&transactionType=DEPOSIT&status=SUCCESS")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(txB.getId()))
                .andExpect(jsonPath("$.content[0].targetAccountNumber").value(accountB.getAccountNumber()))
                .andExpect(jsonPath("$.content[0].targetCustomerName").value("Bob Other"));

        mockMvc.perform(get("/api/transactions?startDate=2026-12-10&endDate=2026-12-01")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Admin dashboard analytics endpoint enforces ADMIN role and executes PostgreSQL aggregations")
    void testAdminDashboardAnalyticsSecurityAndAggregations() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/analytics"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/dashboard/analytics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/dashboard/analytics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalCustomers").isNumber())
                .andExpect(jsonPath("$.summary.totalAccounts").isNumber())
                .andExpect(jsonPath("$.summary.totalBankBalance").isNumber())
                .andExpect(jsonPath("$.summary.overallTransactionVolume").isNumber())
                .andExpect(jsonPath("$.accountsByType").isArray())
                .andExpect(jsonPath("$.accountsByStatus").isArray())
                .andExpect(jsonPath("$.transactionTrends").isArray())
                .andExpect(jsonPath("$.growthTrends").isArray());

        mockMvc.perform(get("/api/admin/dashboard/analytics?startDate=2026-12-10&endDate=2026-12-01")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Admin reports endpoints enforce ADMIN role and execute PostgreSQL report queries")
    void testAdminReportsSecurityAndPostgresExecution() throws Exception {
        String[] reportPaths = new String[] {
                "/api/admin/reports/top-accounts",
                "/api/admin/reports/failed-by-reason",
                "/api/admin/reports/daily-by-type?startDate=2026-01-01&endDate=2026-12-31",
                "/api/admin/reports/high-activity-accounts?minTransactions=0",
                "/api/admin/reports/customer-history/" + customerB.getId()
        };

        for (String path : reportPaths) {
            mockMvc.perform(get(path))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(get(path)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerAToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get(path)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray());
        }

        mockMvc.perform(get("/api/admin/reports/customer-history/" + customerB.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].transactionReference").value(txB.getTransactionReference()));

        mockMvc.perform(get("/api/admin/reports/high-activity-accounts?minTransactions=-1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/reports/daily-by-type?startDate=2026-12-31&endDate=2026-01-01")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/reports/customer-history/999999999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }
}
