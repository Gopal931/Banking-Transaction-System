package com.newgen.banking.controller;

import com.newgen.banking.dto.AdminReportsResponse.CustomerTransactionHistoryItem;
import com.newgen.banking.dto.AdminReportsResponse.DailyTransactionTypeItem;
import com.newgen.banking.dto.AdminReportsResponse.FailedReasonSummaryItem;
import com.newgen.banking.dto.AdminReportsResponse.HighActivityAccountItem;
import com.newgen.banking.dto.AdminReportsResponse.TopAccountVolumeItem;
import com.newgen.banking.exception.GlobalExceptionHandler;
import com.newgen.banking.model.Customer;
import com.newgen.banking.repository.AdminReportsRepository;
import com.newgen.banking.repository.CustomerRepository;
import com.newgen.banking.service.AdminReportsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.FluentQuery;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminReportsControllerTest {

    private MockMvc mockMvc;
    private StubAdminReportsRepository stubRepo;
    private InMemoryCustomerRepository customerRepo;

    @BeforeEach
    void setUp() {
        stubRepo = new StubAdminReportsRepository();
        customerRepo = new InMemoryCustomerRepository();
        AdminReportsService service = new AdminReportsService(stubRepo, customerRepo);
        AdminReportsController controller = new AdminReportsController(service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("All five report endpoints return expected DTO lists")
    void testAllFiveReportsReturnPopulatedResults() throws Exception {
        Customer customer = customerRepo.save(
                new Customer("Alex", "Morgan", "alex@example.com", "+1-555-0101", "ACTIVE"));
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.UTC);

        stubRepo.topAccounts = List.of(new TopAccountVolumeItem(
                1L, "ACCT-CHK-1001", "CHECKING", "ACTIVE", customer.getId(),
                "Alex Morgan", 12L, new BigDecimal("4500.00")));

        stubRepo.failedReasons = List.of(new FailedReasonSummaryItem(
                "INSUFFICIENT_FUNDS", 3L, new BigDecimal("1200.00"), now));

        stubRepo.dailyByType = List.of(new DailyTransactionTypeItem(
                LocalDate.of(2026, 12, 1), "DEPOSIT", 5L, new BigDecimal("3200.00")));

        stubRepo.highActivityAccounts = List.of(new HighActivityAccountItem(
                1L, "ACCT-CHK-1001", "CHECKING", "ACTIVE", new BigDecimal("12450.25"), "USD",
                customer.getId(), "Alex Morgan", 8L, new BigDecimal("3900.00")));

        stubRepo.customerHistory = List.of(new CustomerTransactionHistoryItem(
                10L, "TXN-20261201-001", "DEPOSIT", "SUCCESS", new BigDecimal("500.00"), "USD",
                "Payroll", null, "ACCT-CHK-1001", now));

        mockMvc.perform(get("/api/admin/reports/top-accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accountNumber").value("ACCT-CHK-1001"))
                .andExpect(jsonPath("$[0].transactionVolumeCount").value(12));

        mockMvc.perform(get("/api/admin/reports/failed-by-reason"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].failureReason").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$[0].failureCount").value(3));

        mockMvc.perform(get("/api/admin/reports/daily-by-type?startDate=2026-01-01&endDate=2026-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].transactionDate").value("2026-12-01"))
                .andExpect(jsonPath("$[0].transactionType").value("DEPOSIT"))
                .andExpect(jsonPath("$[0].totalAmount").value(3200.00));
        assertThat(stubRepo.lastStart.toLocalDate()).isEqualTo(LocalDate.of(2026, 1, 1));
        assertThat(stubRepo.lastEnd.toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 1));

        mockMvc.perform(get("/api/admin/reports/high-activity-accounts?minTransactions=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].transactionCount").value(8));
        assertThat(stubRepo.lastMinTransactions).isEqualTo(5L);

        mockMvc.perform(get("/api/admin/reports/customer-history/" + customer.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].transactionReference").value("TXN-20261201-001"))
                .andExpect(jsonPath("$[0].targetAccountNumber").value("ACCT-CHK-1001"));
    }

    @Test
    @DisplayName("All five report endpoints return empty arrays when no matching rows exist")
    void testEmptyResultsHandledSafely() throws Exception {
        Customer customer = customerRepo.save(
                new Customer("Empty", "User", "empty@example.com", "+1-555-0102", "ACTIVE"));
        stubRepo.topAccounts = null;
        stubRepo.failedReasons = null;
        stubRepo.dailyByType = null;
        stubRepo.highActivityAccounts = null;
        stubRepo.customerHistory = null;

        mockMvc.perform(get("/api/admin/reports/top-accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(get("/api/admin/reports/failed-by-reason"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(get("/api/admin/reports/daily-by-type"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(get("/api/admin/reports/high-activity-accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(get("/api/admin/reports/customer-history/" + customer.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    @DisplayName("Report endpoints validate parameters and return 400 / 404 appropriately")
    void testParameterValidationAndMissingCustomer() throws Exception {
        mockMvc.perform(get("/api/admin/reports/daily-by-type?startDate=2026-12-31&endDate=2026-01-01"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/reports/high-activity-accounts?minTransactions=-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/reports/customer-history/0"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/reports/customer-history/999999"))
                .andExpect(status().isNotFound());
    }

    static class StubAdminReportsRepository extends AdminReportsRepository {
        List<TopAccountVolumeItem> topAccounts = Collections.emptyList();
        List<FailedReasonSummaryItem> failedReasons = Collections.emptyList();
        List<DailyTransactionTypeItem> dailyByType = Collections.emptyList();
        List<HighActivityAccountItem> highActivityAccounts = Collections.emptyList();
        List<CustomerTransactionHistoryItem> customerHistory = Collections.emptyList();
        OffsetDateTime lastStart;
        OffsetDateTime lastEnd;
        long lastMinTransactions;

        StubAdminReportsRepository() {
            super((NamedParameterJdbcTemplate) null);
        }

        @Override
        public List<TopAccountVolumeItem> fetchTopAccountsByVolume() {
            return topAccounts;
        }

        @Override
        public List<FailedReasonSummaryItem> fetchFailedTransactionsByReason() {
            return failedReasons;
        }

        @Override
        public List<DailyTransactionTypeItem> fetchDailyTransactionsByType(
                OffsetDateTime startDateTime, OffsetDateTime endDateTime) {
            this.lastStart = startDateTime;
            this.lastEnd = endDateTime;
            return dailyByType;
        }

        @Override
        public List<HighActivityAccountItem> fetchHighActivityAccounts(long minTransactions) {
            this.lastMinTransactions = minTransactions;
            return highActivityAccounts;
        }

        @Override
        public List<CustomerTransactionHistoryItem> fetchCustomerTransactionHistory(
                Long customerId, OffsetDateTime startDateTime, OffsetDateTime endDateTime) {
            this.lastStart = startDateTime;
            this.lastEnd = endDateTime;
            return customerHistory;
        }
    }

    static class InMemoryCustomerRepository implements CustomerRepository {
        private final Map<Long, Customer> store = new ConcurrentHashMap<>();
        private long seq = 0L;

        @Override
        public <S extends Customer> S save(S entity) {
            if (entity.getId() == null) {
                entity.setId(++seq);
            }
            store.put(entity.getId(), entity);
            return entity;
        }

        @Override public boolean existsById(Long id) { return store.containsKey(id); }
        @Override public Optional<Customer> findById(Long id) { return Optional.ofNullable(store.get(id)); }
        @Override public Optional<Customer> findByEmail(String email) { return Optional.empty(); }
        @Override public Page<Customer> searchCustomers(String search, Pageable pageable) { return Page.empty(); }
        @Override public List<Customer> findAll() { return List.copyOf(store.values()); }
        @Override public List<Customer> findAllById(Iterable<Long> ids) { return Collections.emptyList(); }
        @Override public long count() { return store.size(); }
        @Override public void deleteById(Long id) { store.remove(id); }
        @Override public void delete(Customer entity) {}
        @Override public void deleteAllById(Iterable<? extends Long> ids) {}
        @Override public void deleteAll(Iterable<? extends Customer> entities) {}
        @Override public void deleteAll() { store.clear(); }
        @Override public <S extends Customer> List<S> saveAll(Iterable<S> entities) { return Collections.emptyList(); }
        @Override public void flush() {}
        @Override public <S extends Customer> S saveAndFlush(S entity) { return save(entity); }
        @Override public <S extends Customer> List<S> saveAllAndFlush(Iterable<S> entities) { return Collections.emptyList(); }
        @Override public void deleteAllInBatch(Iterable<Customer> entities) {}
        @Override public void deleteAllByIdInBatch(Iterable<Long> ids) {}
        @Override public void deleteAllInBatch() {}
        @Override public Customer getOne(Long id) { return store.get(id); }
        @Override public Customer getById(Long id) { return store.get(id); }
        @Override public Customer getReferenceById(Long id) { return store.get(id); }
        @Override public <S extends Customer> Optional<S> findOne(Example<S> example) { return Optional.empty(); }
        @Override public <S extends Customer> List<S> findAll(Example<S> example) { return Collections.emptyList(); }
        @Override public <S extends Customer> List<S> findAll(Example<S> example, Sort sort) { return Collections.emptyList(); }
        @Override public <S extends Customer> Page<S> findAll(Example<S> example, Pageable pageable) { return Page.empty(); }
        @Override public <S extends Customer> long count(Example<S> example) { return 0; }
        @Override public <S extends Customer> boolean exists(Example<S> example) { return false; }
        @Override public <S extends Customer, R> R findBy(Example<S> example, Function<FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
        @Override public List<Customer> findAll(Sort sort) { return findAll(); }
        @Override public Page<Customer> findAll(Pageable pageable) { return Page.empty(); }
    }
}
