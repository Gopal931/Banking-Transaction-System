package com.newgen.banking.repository;

import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.DistributionItem;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.GrowthTrendPoint;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.SummaryMetrics;
import com.newgen.banking.dto.AdminDashboardAnalyticsResponse.TransactionTrendPoint;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Database-side PostgreSQL aggregation queries for the Admin Dashboard.
 */
@Repository
public class AdminAnalyticsRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public AdminAnalyticsRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public SummaryMetrics fetchSummaryMetrics(OffsetDateTime flowStart, OffsetDateTime flowEnd) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("flowStart", flowStart, Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("flowEnd", flowEnd, Types.TIMESTAMP_WITH_TIMEZONE);

        String sql = """
                SELECT
                    (SELECT COUNT(*) FROM customer) AS total_customers,
                    (SELECT COUNT(*) FROM account) AS total_accounts,
                    (SELECT COALESCE(SUM(balance), 0) FROM account) AS total_bank_balance,
                    (SELECT COUNT(*) FROM bank_transaction
                     WHERE status = 'SUCCESS' AND created_at >= :flowStart AND created_at < :flowEnd) AS total_successful_tx,
                    (
                        (SELECT COUNT(*) FROM failed_transaction
                         WHERE failed_at >= :flowStart AND failed_at < :flowEnd)
                        +
                        (SELECT COUNT(*) FROM bank_transaction bt
                         WHERE bt.status = 'FAILED'
                           AND bt.created_at >= :flowStart AND bt.created_at < :flowEnd
                           AND NOT EXISTS (
                               SELECT 1 FROM failed_transaction ft WHERE ft.transaction_reference = bt.transaction_reference
                           ))
                    ) AS total_failed_tx,
                    (SELECT COUNT(*) FROM bank_transaction
                     WHERE status = 'REVERSED' AND created_at >= :flowStart AND created_at < :flowEnd) AS total_reversed_tx,
                    (SELECT COALESCE(SUM(amount), 0) FROM bank_transaction
                     WHERE status = 'SUCCESS' AND transaction_type = 'DEPOSIT'
                       AND created_at >= :flowStart AND created_at < :flowEnd) AS total_deposits,
                    (SELECT COALESCE(SUM(amount), 0) FROM bank_transaction
                     WHERE status = 'SUCCESS' AND transaction_type = 'WITHDRAWAL'
                       AND created_at >= :flowStart AND created_at < :flowEnd) AS total_withdrawals,
                    (SELECT COALESCE(SUM(amount), 0) FROM bank_transaction
                     WHERE status = 'SUCCESS' AND transaction_type = 'TRANSFER'
                       AND created_at >= :flowStart AND created_at < :flowEnd) AS total_transfers,
                    (SELECT COALESCE(SUM(amount), 0) FROM bank_transaction
                     WHERE status = 'SUCCESS'
                       AND created_at >= :flowStart AND created_at < :flowEnd) AS overall_volume
                """;

        return jdbcTemplate.queryForObject(sql, params, (rs, rowNum) -> new SummaryMetrics(
                rs.getLong("total_customers"),
                rs.getLong("total_accounts"),
                nonNullAmount(rs.getBigDecimal("total_bank_balance")),
                rs.getLong("total_successful_tx"),
                rs.getLong("total_failed_tx"),
                rs.getLong("total_reversed_tx"),
                nonNullAmount(rs.getBigDecimal("total_deposits")),
                nonNullAmount(rs.getBigDecimal("total_withdrawals")),
                nonNullAmount(rs.getBigDecimal("total_transfers")),
                nonNullAmount(rs.getBigDecimal("overall_volume"))
        ));
    }

    public List<DistributionItem> fetchAccountDistributionByType() {
        String sql = """
                SELECT account_type AS label, COUNT(*) AS cnt, COALESCE(SUM(balance), 0) AS total_balance
                FROM account
                GROUP BY account_type
                ORDER BY cnt DESC, account_type ASC
                """;
        return jdbcTemplate.query(sql, (rs, rowNum) -> new DistributionItem(
                rs.getString("label"),
                rs.getLong("cnt"),
                nonNullAmount(rs.getBigDecimal("total_balance"))
        ));
    }

    public List<DistributionItem> fetchAccountDistributionByStatus() {
        String sql = """
                SELECT status AS label, COUNT(*) AS cnt, COALESCE(SUM(balance), 0) AS total_balance
                FROM account
                GROUP BY status
                ORDER BY cnt DESC, status ASC
                """;
        return jdbcTemplate.query(sql, (rs, rowNum) -> new DistributionItem(
                rs.getString("label"),
                rs.getLong("cnt"),
                nonNullAmount(rs.getBigDecimal("total_balance"))
        ));
    }

    public List<TransactionTrendPoint> fetchTransactionTrends(OffsetDateTime trendStart, OffsetDateTime trendEnd) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("trendStart", trendStart, Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("trendEnd", trendEnd, Types.TIMESTAMP_WITH_TIMEZONE);

        String sql = """
                SELECT
                    CAST(created_at AT TIME ZONE 'UTC' AS date) AS tx_date,
                    COALESCE(SUM(CASE WHEN status = 'SUCCESS' AND transaction_type = 'DEPOSIT' THEN amount ELSE 0 END), 0) AS deposit_amount,
                    COALESCE(SUM(CASE WHEN status = 'SUCCESS' AND transaction_type = 'WITHDRAWAL' THEN amount ELSE 0 END), 0) AS withdrawal_amount,
                    COALESCE(SUM(CASE WHEN status = 'SUCCESS' AND transaction_type = 'TRANSFER' THEN amount ELSE 0 END), 0) AS transfer_amount,
                    COUNT(*) AS total_count
                FROM bank_transaction
                WHERE created_at >= :trendStart AND created_at < :trendEnd
                GROUP BY CAST(created_at AT TIME ZONE 'UTC' AS date)
                ORDER BY tx_date ASC
                """;

        return jdbcTemplate.query(sql, params, (rs, rowNum) -> {
            Date sqlDate = rs.getDate("tx_date");
            LocalDate date = sqlDate != null ? sqlDate.toLocalDate() : null;
            return new TransactionTrendPoint(
                    date,
                    nonNullAmount(rs.getBigDecimal("deposit_amount")),
                    nonNullAmount(rs.getBigDecimal("withdrawal_amount")),
                    nonNullAmount(rs.getBigDecimal("transfer_amount")),
                    rs.getLong("total_count")
            );
        });
    }

    public List<GrowthTrendPoint> fetchGrowthTrends(OffsetDateTime trendStart, OffsetDateTime trendEnd) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("trendStart", trendStart, Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("trendEnd", trendEnd, Types.TIMESTAMP_WITH_TIMEZONE);

        String sql = """
                WITH customer_daily AS (
                    SELECT CAST(created_at AT TIME ZONE 'UTC' AS date) AS dt, COUNT(*) AS cnt
                    FROM customer
                    WHERE created_at >= :trendStart AND created_at < :trendEnd
                    GROUP BY CAST(created_at AT TIME ZONE 'UTC' AS date)
                ),
                account_daily AS (
                    SELECT CAST(created_at AT TIME ZONE 'UTC' AS date) AS dt, COUNT(*) AS cnt
                    FROM account
                    WHERE created_at >= :trendStart AND created_at < :trendEnd
                    GROUP BY CAST(created_at AT TIME ZONE 'UTC' AS date)
                )
                SELECT
                    COALESCE(c.dt, a.dt) AS dt,
                    COALESCE(c.cnt, 0) AS new_customers,
                    COALESCE(a.cnt, 0) AS new_accounts
                FROM customer_daily c
                FULL OUTER JOIN account_daily a ON c.dt = a.dt
                ORDER BY COALESCE(c.dt, a.dt) ASC
                """;

        return jdbcTemplate.query(sql, params, (rs, rowNum) -> {
            Date sqlDate = rs.getDate("dt");
            LocalDate date = sqlDate != null ? sqlDate.toLocalDate() : null;
            return new GrowthTrendPoint(
                    date,
                    rs.getLong("new_customers"),
                    rs.getLong("new_accounts")
            );
        });
    }

    private BigDecimal nonNullAmount(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
