package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * Response DTOs for the Admin SQL Reports API ({@code /api/admin/reports/**}).
 */
public final class AdminReportsResponse {

    private AdminReportsResponse() {
    }

    public static class TopAccountVolumeItem {
        private Long accountId;
        private String accountNumber;
        private String accountType;
        private String accountStatus;
        private Long customerId;
        private String customerName;
        private long transactionVolumeCount;
        private BigDecimal totalTransactionAmount;

        public TopAccountVolumeItem() {
        }

        public TopAccountVolumeItem(
                Long accountId,
                String accountNumber,
                String accountType,
                String accountStatus,
                Long customerId,
                String customerName,
                long transactionVolumeCount,
                BigDecimal totalTransactionAmount) {
            this.accountId = accountId;
            this.accountNumber = accountNumber;
            this.accountType = accountType;
            this.accountStatus = accountStatus;
            this.customerId = customerId;
            this.customerName = customerName;
            this.transactionVolumeCount = transactionVolumeCount;
            this.totalTransactionAmount = totalTransactionAmount;
        }

        public Long getAccountId() {
            return accountId;
        }

        public void setAccountId(Long accountId) {
            this.accountId = accountId;
        }

        public String getAccountNumber() {
            return accountNumber;
        }

        public void setAccountNumber(String accountNumber) {
            this.accountNumber = accountNumber;
        }

        public String getAccountType() {
            return accountType;
        }

        public void setAccountType(String accountType) {
            this.accountType = accountType;
        }

        public String getAccountStatus() {
            return accountStatus;
        }

        public void setAccountStatus(String accountStatus) {
            this.accountStatus = accountStatus;
        }

        public Long getCustomerId() {
            return customerId;
        }

        public void setCustomerId(Long customerId) {
            this.customerId = customerId;
        }

        public String getCustomerName() {
            return customerName;
        }

        public void setCustomerName(String customerName) {
            this.customerName = customerName;
        }

        public long getTransactionVolumeCount() {
            return transactionVolumeCount;
        }

        public void setTransactionVolumeCount(long transactionVolumeCount) {
            this.transactionVolumeCount = transactionVolumeCount;
        }

        public BigDecimal getTotalTransactionAmount() {
            return totalTransactionAmount;
        }

        public void setTotalTransactionAmount(BigDecimal totalTransactionAmount) {
            this.totalTransactionAmount = totalTransactionAmount;
        }
    }

    public static class FailedReasonSummaryItem {
        private String failureReason;
        private long failureCount;
        private BigDecimal totalAttemptedAmount;
        private OffsetDateTime latestFailureAt;

        public FailedReasonSummaryItem() {
        }

        public FailedReasonSummaryItem(
                String failureReason,
                long failureCount,
                BigDecimal totalAttemptedAmount,
                OffsetDateTime latestFailureAt) {
            this.failureReason = failureReason;
            this.failureCount = failureCount;
            this.totalAttemptedAmount = totalAttemptedAmount;
            this.latestFailureAt = latestFailureAt;
        }

        public String getFailureReason() {
            return failureReason;
        }

        public void setFailureReason(String failureReason) {
            this.failureReason = failureReason;
        }

        public long getFailureCount() {
            return failureCount;
        }

        public void setFailureCount(long failureCount) {
            this.failureCount = failureCount;
        }

        public BigDecimal getTotalAttemptedAmount() {
            return totalAttemptedAmount;
        }

        public void setTotalAttemptedAmount(BigDecimal totalAttemptedAmount) {
            this.totalAttemptedAmount = totalAttemptedAmount;
        }

        public OffsetDateTime getLatestFailureAt() {
            return latestFailureAt;
        }

        public void setLatestFailureAt(OffsetDateTime latestFailureAt) {
            this.latestFailureAt = latestFailureAt;
        }
    }

    public static class DailyTransactionTypeItem {
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        private LocalDate transactionDate;
        private String transactionType;
        private long transactionCount;
        private BigDecimal totalAmount;

        public DailyTransactionTypeItem() {
        }

        public DailyTransactionTypeItem(
                LocalDate transactionDate,
                String transactionType,
                long transactionCount,
                BigDecimal totalAmount) {
            this.transactionDate = transactionDate;
            this.transactionType = transactionType;
            this.transactionCount = transactionCount;
            this.totalAmount = totalAmount;
        }

        public LocalDate getTransactionDate() {
            return transactionDate;
        }

        public void setTransactionDate(LocalDate transactionDate) {
            this.transactionDate = transactionDate;
        }

        public String getTransactionType() {
            return transactionType;
        }

        public void setTransactionType(String transactionType) {
            this.transactionType = transactionType;
        }

        public long getTransactionCount() {
            return transactionCount;
        }

        public void setTransactionCount(long transactionCount) {
            this.transactionCount = transactionCount;
        }

        public BigDecimal getTotalAmount() {
            return totalAmount;
        }

        public void setTotalAmount(BigDecimal totalAmount) {
            this.totalAmount = totalAmount;
        }
    }

    public static class HighActivityAccountItem {
        private Long accountId;
        private String accountNumber;
        private String accountType;
        private String accountStatus;
        private BigDecimal balance;
        private String currency;
        private Long customerId;
        private String customerName;
        private long transactionCount;
        private BigDecimal totalTransactionAmount;

        public HighActivityAccountItem() {
        }

        public HighActivityAccountItem(
                Long accountId,
                String accountNumber,
                String accountType,
                String accountStatus,
                BigDecimal balance,
                String currency,
                Long customerId,
                String customerName,
                long transactionCount,
                BigDecimal totalTransactionAmount) {
            this.accountId = accountId;
            this.accountNumber = accountNumber;
            this.accountType = accountType;
            this.accountStatus = accountStatus;
            this.balance = balance;
            this.currency = currency;
            this.customerId = customerId;
            this.customerName = customerName;
            this.transactionCount = transactionCount;
            this.totalTransactionAmount = totalTransactionAmount;
        }

        public Long getAccountId() {
            return accountId;
        }

        public void setAccountId(Long accountId) {
            this.accountId = accountId;
        }

        public String getAccountNumber() {
            return accountNumber;
        }

        public void setAccountNumber(String accountNumber) {
            this.accountNumber = accountNumber;
        }

        public String getAccountType() {
            return accountType;
        }

        public void setAccountType(String accountType) {
            this.accountType = accountType;
        }

        public String getAccountStatus() {
            return accountStatus;
        }

        public void setAccountStatus(String accountStatus) {
            this.accountStatus = accountStatus;
        }

        public BigDecimal getBalance() {
            return balance;
        }

        public void setBalance(BigDecimal balance) {
            this.balance = balance;
        }

        public String getCurrency() {
            return currency;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }

        public Long getCustomerId() {
            return customerId;
        }

        public void setCustomerId(Long customerId) {
            this.customerId = customerId;
        }

        public String getCustomerName() {
            return customerName;
        }

        public void setCustomerName(String customerName) {
            this.customerName = customerName;
        }

        public long getTransactionCount() {
            return transactionCount;
        }

        public void setTransactionCount(long transactionCount) {
            this.transactionCount = transactionCount;
        }

        public BigDecimal getTotalTransactionAmount() {
            return totalTransactionAmount;
        }

        public void setTotalTransactionAmount(BigDecimal totalTransactionAmount) {
            this.totalTransactionAmount = totalTransactionAmount;
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class CustomerTransactionHistoryItem {
        private Long transactionId;
        private String transactionReference;
        private String transactionType;
        private String status;
        private BigDecimal amount;
        private String currency;
        private String description;
        private String sourceAccountNumber;
        private String targetAccountNumber;
        private OffsetDateTime createdAt;

        public CustomerTransactionHistoryItem() {
        }

        public CustomerTransactionHistoryItem(
                Long transactionId,
                String transactionReference,
                String transactionType,
                String status,
                BigDecimal amount,
                String currency,
                String description,
                String sourceAccountNumber,
                String targetAccountNumber,
                OffsetDateTime createdAt) {
            this.transactionId = transactionId;
            this.transactionReference = transactionReference;
            this.transactionType = transactionType;
            this.status = status;
            this.amount = amount;
            this.currency = currency;
            this.description = description;
            this.sourceAccountNumber = sourceAccountNumber;
            this.targetAccountNumber = targetAccountNumber;
            this.createdAt = createdAt;
        }

        public Long getTransactionId() {
            return transactionId;
        }

        public void setTransactionId(Long transactionId) {
            this.transactionId = transactionId;
        }

        public String getTransactionReference() {
            return transactionReference;
        }

        public void setTransactionReference(String transactionReference) {
            this.transactionReference = transactionReference;
        }

        public String getTransactionType() {
            return transactionType;
        }

        public void setTransactionType(String transactionType) {
            this.transactionType = transactionType;
        }

        public String getStatus() {
            return status;
        }

        public void setStatus(String status) {
            this.status = status;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public void setAmount(BigDecimal amount) {
            this.amount = amount;
        }

        public String getCurrency() {
            return currency;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public String getSourceAccountNumber() {
            return sourceAccountNumber;
        }

        public void setSourceAccountNumber(String sourceAccountNumber) {
            this.sourceAccountNumber = sourceAccountNumber;
        }

        public String getTargetAccountNumber() {
            return targetAccountNumber;
        }

        public void setTargetAccountNumber(String targetAccountNumber) {
            this.targetAccountNumber = targetAccountNumber;
        }

        public OffsetDateTime getCreatedAt() {
            return createdAt;
        }

        public void setCreatedAt(OffsetDateTime createdAt) {
            this.createdAt = createdAt;
        }
    }
}
