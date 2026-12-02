package com.newgen.banking.repository;

import com.newgen.banking.dto.AdminReportsResponse.CustomerTransactionHistoryItem;
import com.newgen.banking.dto.AdminReportsResponse.DailyTransactionTypeItem;
import com.newgen.banking.dto.AdminReportsResponse.FailedReasonSummaryItem;
import com.newgen.banking.dto.AdminReportsResponse.HighActivityAccountItem;
import com.newgen.banking.dto.AdminReportsResponse.TopAccountVolumeItem;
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
 * Database-side PostgreSQL reporting queries matching {@code database/reports.sql}.
 */
@Repository
public class AdminReportsRepository {

    private static final String ACCOUNT_TX_PARTICIPATION_CTE = """
            WITH account_tx_participation AS (
                SELECT source_account_id AS account_id, id AS transaction_id, amount
                FROM bank_transaction
                WHERE status = 'SUCCESS'
                  AND source_account_id IS NOT NULL
                UNION
                SELECT target_account_id AS account_id, id AS transaction_id, amount
                FROM bank_transaction
                WHERE status = 'SUCCESS'
                  AND target_account_id IS NOT NULL
            )
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public AdminReportsRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<TopAccountVolumeItem> fetchTopAccountsByVolume() {
        String sql = ACCOUNT_TX_PARTICIPATION_CTE + """
                SELECT
                    a.id AS account_id,
                    a.account_number,
                    a.account_type,
                    a.status AS account_status,
                    c.id AS customer_id,
                    c.first_name || ' ' || c.last_name AS customer_name,
                    COUNT(p.transaction_id) AS transaction_volume_count,
                    COALESCE(SUM(p.amount), 0.00) AS total_transaction_amount
                FROM account a
                JOIN customer c ON c.id = a.customer_id
                LEFT JOIN account_tx_participation p ON p.account_id = a.id
                GROUP BY a.id, a.account_number, a.account_type, a.status, c.id, c.first_name, c.last_name
                ORDER BY transaction_volume_count DESC, total_transaction_amount DESC, a.id ASC
                LIMIT 10
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> new TopAccountVolumeItem(
                rs.getLong("account_id"),
                rs.getString("account_number"),
                rs.getString("account_type"),
                rs.getString("account_status"),
                rs.getLong("customer_id"),
                rs.getString("customer_name"),
                rs.getLong("transaction_volume_count"),
                nonNullAmount(rs.getBigDecimal("total_transaction_amount"))
        ));
    }

    public List<FailedReasonSummaryItem> fetchFailedTransactionsByReason() {
        String sql = """
                WITH unified_failures AS (
                    SELECT
                        ft.error_code AS failure_reason,
                        ft.amount,
                        ft.failed_at AS occurred_at
                    FROM failed_transaction ft
                    UNION ALL
                    SELECT
                        'TRANSACTION_FAILED' AS failure_reason,
                        bt.amount,
                        bt.created_at AS occurred_at
                    FROM bank_transaction bt
                    WHERE bt.status = 'FAILED'
                      AND NOT EXISTS (
                          SELECT 1
                          FROM failed_transaction ft
                          WHERE ft.transaction_reference = bt.transaction_reference
                      )
                )
                SELECT
                    failure_reason,
                    COUNT(*) AS failure_count,
                    COALESCE(SUM(amount), 0.00) AS total_attempted_amount,
                    MAX(occurred_at) AS latest_failure_at
                FROM unified_failures
                GROUP BY failure_reason
                ORDER BY failure_count DESC, total_attempted_amount DESC, failure_reason ASC
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> new FailedReasonSummaryItem(
                rs.getString("failure_reason"),
                rs.getLong("failure_count"),
                nonNullAmount(rs.getBigDecimal("total_attempted_amount")),
                rs.getObject("latest_failure_at", OffsetDateTime.class)
        ));
    }

    public List<DailyTransactionTypeItem> fetchDailyTransactionsByType(
            OffsetDateTime startDateTime,
            OffsetDateTime endDateTime) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("startDateTime", startDateTime, Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("endDateTime", endDateTime, Types.TIMESTAMP_WITH_TIMEZONE);

        String sql = """
                SELECT
                    CAST(bt.created_at AT TIME ZONE 'UTC' AS date) AS transaction_date,
                    bt.transaction_type,
                    COUNT(*) AS transaction_count,
                    COALESCE(SUM(bt.amount), 0.00) AS total_amount
                FROM bank_transaction bt
                WHERE bt.status = 'SUCCESS'
                  AND bt.created_at >= :startDateTime
                  AND bt.created_at < :endDateTime
                GROUP BY CAST(bt.created_at AT TIME ZONE 'UTC' AS date), bt.transaction_type
                ORDER BY transaction_date DESC, bt.transaction_type ASC
                """;

        return jdbcTemplate.query(sql, params, (rs, rowNum) -> {
            Date sqlDate = rs.getDate("transaction_date");
            LocalDate date = sqlDate != null ? sqlDate.toLocalDate() : null;
            return new DailyTransactionTypeItem(
                    date,
                    rs.getString("transaction_type"),
                    rs.getLong("transaction_count"),
                    nonNullAmount(rs.getBigDecimal("total_amount"))
            );
        });
    }

    public List<HighActivityAccountItem> fetchHighActivityAccounts(long minTransactions) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("minTransactions", minTransactions);

        String sql = ACCOUNT_TX_PARTICIPATION_CTE + """
                SELECT
                    a.id AS account_id,
                    a.account_number,
                    a.account_type,
                    a.status AS account_status,
                    a.balance,
                    a.currency,
                    c.id AS customer_id,
                    c.first_name || ' ' || c.last_name AS customer_name,
                    COUNT(p.transaction_id) AS transaction_count,
                    COALESCE(SUM(p.amount), 0.00) AS total_transaction_amount
                FROM account a
                JOIN customer c ON c.id = a.customer_id
                JOIN account_tx_participation p ON p.account_id = a.id
                GROUP BY a.id, a.account_number, a.account_type, a.status, a.balance, a.currency,
                         c.id, c.first_name, c.last_name
                HAVING COUNT(p.transaction_id) > :minTransactions
                ORDER BY transaction_count DESC, total_transaction_amount DESC, a.id ASC
                """;

        return jdbcTemplate.query(sql, params, (rs, rowNum) -> new HighActivityAccountItem(
                rs.getLong("account_id"),
                rs.getString("account_number"),
                rs.getString("account_type"),
                rs.getString("account_status"),
                nonNullAmount(rs.getBigDecimal("balance")),
                rs.getString("currency"),
                rs.getLong("customer_id"),
                rs.getString("customer_name"),
                rs.getLong("transaction_count"),
                nonNullAmount(rs.getBigDecimal("total_transaction_amount"))
        ));
    }

    public List<CustomerTransactionHistoryItem> fetchCustomerTransactionHistory(
            Long customerId,
            OffsetDateTime startDateTime,
            OffsetDateTime endDateTime) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("customerId", customerId)
                .addValue("startDateTime", startDateTime, Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("endDateTime", endDateTime, Types.TIMESTAMP_WITH_TIMEZONE);

        String sql = """
                WITH customer_transactions AS (
                    SELECT DISTINCT bt.id
                    FROM bank_transaction bt
                    JOIN account a ON (bt.source_account_id = a.id OR bt.target_account_id = a.id)
                    WHERE a.customer_id = :customerId
                      AND bt.created_at >= :startDateTime
                      AND bt.created_at < :endDateTime
                )
                SELECT
                    bt.id AS transaction_id,
                    bt.transaction_reference,
                    bt.transaction_type,
                    bt.status,
                    bt.amount,
                    bt.currency,
                    bt.description,
                    sa.account_number AS source_account_number,
                    ta.account_number AS target_account_number,
                    bt.created_at
                FROM customer_transactions ct
                JOIN bank_transaction bt ON bt.id = ct.id
                LEFT JOIN account sa ON sa.id = bt.source_account_id
                LEFT JOIN account ta ON ta.id = bt.target_account_id
                ORDER BY bt.created_at DESC, bt.id DESC
                """;

        return jdbcTemplate.query(sql, params, (rs, rowNum) -> new CustomerTransactionHistoryItem(
                rs.getLong("transaction_id"),
                rs.getString("transaction_reference"),
                rs.getString("transaction_type"),
                rs.getString("status"),
                nonNullAmount(rs.getBigDecimal("amount")),
                rs.getString("currency"),
                rs.getString("description"),
                rs.getString("source_account_number"),
                rs.getString("target_account_number"),
                rs.getObject("created_at", OffsetDateTime.class)
        ));
    }

    private BigDecimal nonNullAmount(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
