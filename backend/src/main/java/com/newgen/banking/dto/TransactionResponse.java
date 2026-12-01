package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.newgen.banking.model.BankTransaction;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

 //Response DTO returned after transaction processing.

@JsonInclude(JsonInclude.Include.NON_NULL)
public class TransactionResponse {

    private Long id;
    private String transactionReference;
    private Long sourceAccountId;
    private Long targetAccountId;
    private String sourceAccountNumber;
    private String targetAccountNumber;
    private String sourceCustomerName;
    private String targetCustomerName;
    private String transactionType;
    private BigDecimal amount;
    private String currency;
    private String status;
    private String description;
    private BigDecimal updatedBalance;
    private OffsetDateTime createdAt;

    public TransactionResponse() {
    }

    public TransactionResponse(Long id, String transactionReference, Long sourceAccountId, Long targetAccountId,
                               String transactionType, BigDecimal amount, String currency, String status,
                               String description, BigDecimal updatedBalance, OffsetDateTime createdAt) {
        this.id = id;
        this.transactionReference = transactionReference;
        this.sourceAccountId = sourceAccountId;
        this.targetAccountId = targetAccountId;
        this.transactionType = transactionType;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.description = description;
        this.updatedBalance = updatedBalance;
        this.createdAt = createdAt;
    }

    public static TransactionResponse fromEntity(BankTransaction tx) {
        return fromEntity(tx, null);
    }

    public static TransactionResponse fromEntity(BankTransaction tx, BigDecimal updatedBalance) {
        return new TransactionResponse(
                tx.getId(),
                tx.getTransactionReference(),
                tx.getSourceAccount() != null ? tx.getSourceAccount().getId() : null,
                tx.getTargetAccount() != null ? tx.getTargetAccount().getId() : null,
                tx.getTransactionType(),
                tx.getAmount(),
                tx.getCurrency(),
                tx.getStatus(),
                tx.getDescription(),
                updatedBalance,
                tx.getCreatedAt()
        );
    }

    public static TransactionResponse fromEntityWithDetails(BankTransaction tx) {
        TransactionResponse response = fromEntity(tx, null);
        if (tx.getSourceAccount() != null) {
            response.setSourceAccountNumber(tx.getSourceAccount().getAccountNumber());
            response.setSourceCustomerName(formatCustomerName(tx.getSourceAccount().getCustomer()));
        }
        if (tx.getTargetAccount() != null) {
            response.setTargetAccountNumber(tx.getTargetAccount().getAccountNumber());
            response.setTargetCustomerName(formatCustomerName(tx.getTargetAccount().getCustomer()));
        }
        return response;
    }

    private static String formatCustomerName(com.newgen.banking.model.Customer customer) {
        if (customer == null) {
            return null;
        }
        String first = customer.getFirstName() != null ? customer.getFirstName().trim() : "";
        String last = customer.getLastName() != null ? customer.getLastName().trim() : "";
        String combined = (first + " " + last).trim();
        return combined.isEmpty() ? null : combined;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTransactionReference() {
        return transactionReference;
    }

    public void setTransactionReference(String transactionReference) {
        this.transactionReference = transactionReference;
    }

    public Long getSourceAccountId() {
        return sourceAccountId;
    }

    public void setSourceAccountId(Long sourceAccountId) {
        this.sourceAccountId = sourceAccountId;
    }

    public Long getTargetAccountId() {
        return targetAccountId;
    }

    public void setTargetAccountId(Long targetAccountId) {
        this.targetAccountId = targetAccountId;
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

    public String getSourceCustomerName() {
        return sourceCustomerName;
    }

    public void setSourceCustomerName(String sourceCustomerName) {
        this.sourceCustomerName = sourceCustomerName;
    }

    public String getTargetCustomerName() {
        return targetCustomerName;
    }

    public void setTargetCustomerName(String targetCustomerName) {
        this.targetCustomerName = targetCustomerName;
    }

    public String getTransactionType() {
        return transactionType;
    }

    public void setTransactionType(String transactionType) {
        this.transactionType = transactionType;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public BigDecimal getUpdatedBalance() {
        return updatedBalance;
    }

    public void setUpdatedBalance(BigDecimal updatedBalance) {
        this.updatedBalance = updatedBalance;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
