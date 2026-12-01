package com.newgen.banking.service;

import com.newgen.banking.dto.AdminDashboardAnalyticsResponse;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.DistributionItem;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.GrowthTrendPoint;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.SummaryMetrics;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.TransactionTrendPoint;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.repository.AdminAnalyticsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;

/**
 * Read-only service aggregating banking analytics for the Admin Dashboard.
 */
@Service
public class AdminAnalyticsService {

    private static final OffsetDateTime MIN_TIME = OffsetDateTime.of(1970, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime MAX_TIME = OffsetDateTime.of(9999, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);
    private static final int DEFAULT_TREND_DAYS = 30;

    private final AdminAnalyticsRepository adminAnalyticsRepository;

    public AdminAnalyticsService(AdminAnalyticsRepository adminAnalyticsRepository) {
        this.adminAnalyticsRepository = adminAnalyticsRepository;
    }

    @Transactional(readOnly = true)
    public AdminDashboardAnalyticsResponse getDashboardAnalytics(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new InvalidRequestException("startDate must not be after endDate");
        }

        OffsetDateTime flowStart = startDate != null
                ? startDate.atStartOfDay().atOffset(ZoneOffset.UTC)
                : MIN_TIME;
        OffsetDateTime flowEnd = endDate != null
                ? endDate.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)
                : MAX_TIME;

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        LocalDate trendEndDate = endDate != null ? endDate : todayUtc;
        LocalDate trendStartDate = startDate != null
                ? startDate
                : trendEndDate.minusDays(DEFAULT_TREND_DAYS - 1);
        if (trendStartDate.isAfter(trendEndDate)) {
            trendStartDate = trendEndDate.minusDays(DEFAULT_TREND_DAYS - 1);
        }

        OffsetDateTime trendStart = trendStartDate.atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime trendEnd = trendEndDate.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);

        SummaryMetrics summary = adminAnalyticsRepository.fetchSummaryMetrics(flowStart, flowEnd);
        if (summary == null) {
            summary = new SummaryMetrics(
                    0L, 0L, BigDecimal.ZERO, 0L, 0L, 0L,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
            );
        }

        List<DistributionItem> byType = nonNullList(adminAnalyticsRepository.fetchAccountDistributionByType());
        List<DistributionItem> byStatus = nonNullList(adminAnalyticsRepository.fetchAccountDistributionByStatus());
        List<TransactionTrendPoint> txTrends = nonNullList(adminAnalyticsRepository.fetchTransactionTrends(trendStart, trendEnd));
        List<GrowthTrendPoint> growthTrends = nonNullList(adminAnalyticsRepository.fetchGrowthTrends(trendStart, trendEnd));

        return new AdminDashboardAnalyticsResponse(
                summary,
                byType,
                byStatus,
                txTrends,
                growthTrends,
                trendStartDate,
                trendEndDate
        );
    }

    private <T> List<T> nonNullList(List<T> items) {
        return items != null ? items : Collections.emptyList();
    }
}
