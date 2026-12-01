package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Read-only analytics payload for the Admin Dashboard.
 * Distinguishes current database snapshots (customers, accounts, bank-held balances)
 * from date-filtered transaction flow metrics and time-series trends.
 */
public class AdminDashboardAnalyticsResponse {

    private SummaryMetrics summary;
    private List<DistributionItem> accountsByType;
    private List<DistributionItem> accountsByStatus;
    private List<TransactionTrendPoint> transactionTrends;
    private List<GrowthTrendPoint> growthTrends;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate trendStartDate;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate trendEndDate;

    public AdminDashboardAnalyticsResponse() {
    }

    public AdminDashboardAnalyticsResponse(
            SummaryMetrics summary,
            List<DistributionItem> accountsByType,
            List<DistributionItem> accountsByStatus,
            List<TransactionTrendPoint> transactionTrends,
            List<GrowthTrendPoint> growthTrends,
            LocalDate trendStartDate,
            LocalDate trendEndDate) {
        this.summary = summary;
        this.accountsByType = accountsByType;
        this.accountsByStatus = accountsByStatus;
        this.transactionTrends = transactionTrends;
        this.growthTrends = growthTrends;
        this.trendStartDate = trendStartDate;
        this.trendEndDate = trendEndDate;
    }

    public SummaryMetrics getSummary() {
        return summary;
    }

    public void setSummary(SummaryMetrics summary) {
        this.summary = summary;
    }

    public List<DistributionItem> getAccountsByType() {
        return accountsByType;
    }

    public void setAccountsByType(List<DistributionItem> accountsByType) {
        this.accountsByType = accountsByType;
    }

    public List<DistributionItem> getAccountsByStatus() {
        return accountsByStatus;
    }

    public void setAccountsByStatus(List<DistributionItem> accountsByStatus) {
        this.accountsByStatus = accountsByStatus;
    }

    public List<TransactionTrendPoint> getTransactionTrends() {
        return transactionTrends;
    }

    public void setTransactionTrends(List<TransactionTrendPoint> transactionTrends) {
        this.transactionTrends = transactionTrends;
    }

    public List<GrowthTrendPoint> getGrowthTrends() {
        return growthTrends;
    }

    public void setGrowthTrends(List<GrowthTrendPoint> growthTrends) {
        this.growthTrends = growthTrends;
    }

    public LocalDate getTrendStartDate() {
        return trendStartDate;
    }

    public void setTrendStartDate(LocalDate trendStartDate) {
        this.trendStartDate = trendStartDate;
    }

    public LocalDate getTrendEndDate() {
        return trendEndDate;
    }

    public void setTrendEndDate(LocalDate trendEndDate) {
        this.trendEndDate = trendEndDate;
    }

    public static class SummaryMetrics {
        private long totalCustomers;
        private long totalAccounts;
        private BigDecimal totalBankBalance;
        private long totalSuccessfulTransactions;
        private long totalFailedTransactions;
        private long totalReversedTransactions;
        private BigDecimal totalDepositsAmount;
        private BigDecimal totalWithdrawalsAmount;
        private BigDecimal totalTransferVolume;
        private BigDecimal overallTransactionVolume;

        public SummaryMetrics() {
        }

        public SummaryMetrics(
                long totalCustomers,
                long totalAccounts,
                BigDecimal totalBankBalance,
                long totalSuccessfulTransactions,
                long totalFailedTransactions,
                long totalReversedTransactions,
                BigDecimal totalDepositsAmount,
                BigDecimal totalWithdrawalsAmount,
                BigDecimal totalTransferVolume,
                BigDecimal overallTransactionVolume) {
            this.totalCustomers = totalCustomers;
            this.totalAccounts = totalAccounts;
            this.totalBankBalance = totalBankBalance;
            this.totalSuccessfulTransactions = totalSuccessfulTransactions;
            this.totalFailedTransactions = totalFailedTransactions;
            this.totalReversedTransactions = totalReversedTransactions;
            this.totalDepositsAmount = totalDepositsAmount;
            this.totalWithdrawalsAmount = totalWithdrawalsAmount;
            this.totalTransferVolume = totalTransferVolume;
            this.overallTransactionVolume = overallTransactionVolume;
        }

        public long getTotalCustomers() {
            return totalCustomers;
        }

        public void setTotalCustomers(long totalCustomers) {
            this.totalCustomers = totalCustomers;
        }

        public long getTotalAccounts() {
            return totalAccounts;
        }

        public void setTotalAccounts(long totalAccounts) {
            this.totalAccounts = totalAccounts;
        }

        public BigDecimal getTotalBankBalance() {
            return totalBankBalance;
        }

        public void setTotalBankBalance(BigDecimal totalBankBalance) {
            this.totalBankBalance = totalBankBalance;
        }

        public long getTotalSuccessfulTransactions() {
            return totalSuccessfulTransactions;
        }

        public void setTotalSuccessfulTransactions(long totalSuccessfulTransactions) {
            this.totalSuccessfulTransactions = totalSuccessfulTransactions;
        }

        public long getTotalFailedTransactions() {
            return totalFailedTransactions;
        }

        public void setTotalFailedTransactions(long totalFailedTransactions) {
            this.totalFailedTransactions = totalFailedTransactions;
        }

        public long getTotalReversedTransactions() {
            return totalReversedTransactions;
        }

        public void setTotalReversedTransactions(long totalReversedTransactions) {
            this.totalReversedTransactions = totalReversedTransactions;
        }

        public BigDecimal getTotalDepositsAmount() {
            return totalDepositsAmount;
        }

        public void setTotalDepositsAmount(BigDecimal totalDepositsAmount) {
            this.totalDepositsAmount = totalDepositsAmount;
        }

        public BigDecimal getTotalWithdrawalsAmount() {
            return totalWithdrawalsAmount;
        }

        public void setTotalWithdrawalsAmount(BigDecimal totalWithdrawalsAmount) {
            this.totalWithdrawalsAmount = totalWithdrawalsAmount;
        }

        public BigDecimal getTotalTransferVolume() {
            return totalTransferVolume;
        }

        public void setTotalTransferVolume(BigDecimal totalTransferVolume) {
            this.totalTransferVolume = totalTransferVolume;
        }

        public BigDecimal getOverallTransactionVolume() {
            return overallTransactionVolume;
        }

        public void setOverallTransactionVolume(BigDecimal overallTransactionVolume) {
            this.overallTransactionVolume = overallTransactionVolume;
        }
    }

    public static class DistributionItem {
        private String label;
        private long count;
        private BigDecimal totalBalance;

        public DistributionItem() {
        }

        public DistributionItem(String label, long count, BigDecimal totalBalance) {
            this.label = label;
            this.count = count;
            this.totalBalance = totalBalance;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public long getCount() {
            return count;
        }

        public void setCount(long count) {
            this.count = count;
        }

        public BigDecimal getTotalBalance() {
            return totalBalance;
        }

        public void setTotalBalance(BigDecimal totalBalance) {
            this.totalBalance = totalBalance;
        }
    }

    public static class TransactionTrendPoint {
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate date;
        private BigDecimal depositAmount;
        private BigDecimal withdrawalAmount;
        private BigDecimal transferAmount;
        private long totalCount;

        public TransactionTrendPoint() {
        }

        public TransactionTrendPoint(
                LocalDate date,
                BigDecimal depositAmount,
                BigDecimal withdrawalAmount,
                BigDecimal transferAmount,
                long totalCount) {
            this.date = date;
            this.depositAmount = depositAmount;
            this.withdrawalAmount = withdrawalAmount;
            this.transferAmount = transferAmount;
            this.totalCount = totalCount;
        }

        public LocalDate getDate() {
            return date;
        }

        public void setDate(LocalDate date) {
            this.date = date;
        }

        public BigDecimal getDepositAmount() {
            return depositAmount;
        }

        public void setDepositAmount(BigDecimal depositAmount) {
            this.depositAmount = depositAmount;
        }

        public BigDecimal getWithdrawalAmount() {
            return withdrawalAmount;
        }

        public void setWithdrawalAmount(BigDecimal withdrawalAmount) {
            this.withdrawalAmount = withdrawalAmount;
        }

        public BigDecimal getTransferAmount() {
            return transferAmount;
        }

        public void setTransferAmount(BigDecimal transferAmount) {
            this.transferAmount = transferAmount;
        }

        public long getTotalCount() {
            return totalCount;
        }

        public void setTotalCount(long totalCount) {
            this.totalCount = totalCount;
        }
    }

    public static class GrowthTrendPoint {
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate date;
        private long newCustomers;
        private long newAccounts;

        public GrowthTrendPoint() {
        }

        public GrowthTrendPoint(LocalDate date, long newCustomers, long newAccounts) {
            this.date = date;
            this.newCustomers = newCustomers;
            this.newAccounts = newAccounts;
        }

        public LocalDate getDate() {
            return date;
        }

        public void setDate(LocalDate date) {
            this.date = date;
        }

        public long getNewCustomers() {
            return newCustomers;
        }

        public void setNewCustomers(long newCustomers) {
            this.newCustomers = newCustomers;
        }

        public long getNewAccounts() {
            return newAccounts;
        }

        public void setNewAccounts(long newAccounts) {
            this.newAccounts = newAccounts;
        }
    }
}
