package com.newgen.banking.controller;

import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.DistributionItem;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.GrowthTrendPoint;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.SummaryMetrics;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.TransactionTrendPoint;
import com.newgen.banking.exception.GlobalExceptionHandler;
import com.newgen.banking.repository.AdminAnalyticsRepository;
import com.newgen.banking.service.AdminAnalyticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminDashboardControllerTest {

    private MockMvc mockMvc;
    private StubAdminAnalyticsRepository stubRepo;

    @BeforeEach
    void setUp() {
        stubRepo = new StubAdminAnalyticsRepository();
        AdminAnalyticsService service = new AdminAnalyticsService(stubRepo);
        AdminDashboardController controller = new AdminDashboardController(service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/admin/dashboard/analytics returns aggregated snapshot, flow metrics, distributions, and trends")
    void testAnalyticsReturnsAggregatedMetrics() throws Exception {
        stubRepo.summary = new SummaryMetrics(
                12L, 20L, new BigDecimal("54000.00"),
                35L, 2L, 1L,
                new BigDecimal("25000.00"), new BigDecimal("8000.00"),
                new BigDecimal("12000.00"), new BigDecimal("45000.00")
        );
        stubRepo.byType = List.of(
                new DistributionItem("CHECKING", 12L, new BigDecimal("30000.00")),
                new DistributionItem("SAVINGS", 8L, new BigDecimal("24000.00"))
        );
        stubRepo.byStatus = List.of(
                new DistributionItem("ACTIVE", 18L, new BigDecimal("52000.00")),
                new DistributionItem("FROZEN", 2L, new BigDecimal("2000.00"))
        );
        stubRepo.txTrends = List.of(
                new TransactionTrendPoint(
                        LocalDate.of(2026, 12, 1),
                        new BigDecimal("1000.00"),
                        new BigDecimal("250.00"),
                        new BigDecimal("500.00"),
                        4L
                )
        );
        stubRepo.growthTrends = List.of(
                new GrowthTrendPoint(LocalDate.of(2026, 12, 1), 2L, 3L)
        );

        mockMvc.perform(get("/api/admin/dashboard/analytics?startDate=2026-12-01&endDate=2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalCustomers").value(12))
                .andExpect(jsonPath("$.summary.totalAccounts").value(20))
                .andExpect(jsonPath("$.summary.totalBankBalance").value(54000.00))
                .andExpect(jsonPath("$.summary.overallTransactionVolume").value(45000.00))
                .andExpect(jsonPath("$.summary.totalFailedTransactions").value(2))
                .andExpect(jsonPath("$.summary.totalReversedTransactions").value(1))
                .andExpect(jsonPath("$.accountsByType[0].label").value("CHECKING"))
                .andExpect(jsonPath("$.accountsByStatus[0].label").value("ACTIVE"))
                .andExpect(jsonPath("$.transactionTrends[0].totalCount").value(4))
                .andExpect(jsonPath("$.growthTrends[0].newCustomers").value(2))
                .andExpect(jsonPath("$.trendStartDate").value("2026-12-01"))
                .andExpect(jsonPath("$.trendEndDate").value("2026-12-01"));

        assertThat(stubRepo.lastFlowStart.toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(stubRepo.lastFlowEnd.toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 2));
    }

    @Test
    @DisplayName("GET /api/admin/dashboard/analytics handles empty database safely with zero defaults")
    void testEmptyDatabaseReturnsZeroDefaults() throws Exception {
        stubRepo.summary = null;
        stubRepo.byType = null;
        stubRepo.byStatus = null;
        stubRepo.txTrends = null;
        stubRepo.growthTrends = null;

        mockMvc.perform(get("/api/admin/dashboard/analytics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalCustomers").value(0))
                .andExpect(jsonPath("$.summary.totalBankBalance").value(0))
                .andExpect(jsonPath("$.summary.overallTransactionVolume").value(0))
                .andExpect(jsonPath("$.accountsByType").isEmpty())
                .andExpect(jsonPath("$.transactionTrends").isEmpty());
    }

    @Test
    @DisplayName("GET /api/admin/dashboard/analytics rejects startDate after endDate with 400")
    void testInvalidDateRangeRejected() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/analytics?startDate=2026-12-10&endDate=2026-12-01"))
                .andExpect(status().isBadRequest());
    }

    static class StubAdminAnalyticsRepository extends AdminAnalyticsRepository {
        SummaryMetrics summary;
        List<DistributionItem> byType = Collections.emptyList();
        List<DistributionItem> byStatus = Collections.emptyList();
        List<TransactionTrendPoint> txTrends = Collections.emptyList();
        List<GrowthTrendPoint> growthTrends = Collections.emptyList();
        OffsetDateTime lastFlowStart;
        OffsetDateTime lastFlowEnd;

        StubAdminAnalyticsRepository() {
            super((NamedParameterJdbcTemplate) null);
        }

        @Override
        public SummaryMetrics fetchSummaryMetrics(OffsetDateTime flowStart, OffsetDateTime flowEnd) {
            this.lastFlowStart = flowStart;
            this.lastFlowEnd = flowEnd;
            return summary;
        }

        @Override
        public List<DistributionItem> fetchAccountDistributionByType() {
            return byType;
        }

        @Override
        public List<DistributionItem> fetchAccountDistributionByStatus() {
            return byStatus;
        }

        @Override
        public List<TransactionTrendPoint> fetchTransactionTrends(OffsetDateTime trendStart, OffsetDateTime trendEnd) {
            return txTrends;
        }

        @Override
        public List<GrowthTrendPoint> fetchGrowthTrends(OffsetDateTime trendStart, OffsetDateTime trendEnd) {
            return growthTrends;
        }
    }
}
