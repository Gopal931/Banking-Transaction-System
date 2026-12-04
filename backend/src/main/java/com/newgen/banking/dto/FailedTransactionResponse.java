package com.newgen.banking.dto;

import com.newgen.banking.model.Account;
import com.newgen.banking.model.FailedTransaction;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Response DTO representing a recorded failed transaction attempt.
 */
public class FailedTransactionResponse {

    private Long id;
    private String transactionReference;
    private Long sourceAccountId;
    private String sourceAccountNumber;
    private Long targetAccountId;
    private String targetAccountNumber;
    private String transactionType;
    private BigDecimal amount;
    private String errorCode;
    private String errorMessage;
    private OffsetDateTime failedAt;

    public FailedTransactionResponse() {
    }

    public static FailedTransactionResponse fromEntity(FailedTransaction entity) {
        FailedTransactionResponse dto = new FailedTransactionResponse();
        dto.setId(entity.getId());
        dto.setTransactionReference(entity.getTransactionReference());
        Account source = entity.getSourceAccount();
        if (source != null) {
            dto.setSourceAccountId(source.getId());
            dto.setSourceAccountNumber(source.getAccountNumber());
        }
        Account target = entity.getTargetAccount();
        if (target != null) {
            dto.setTargetAccountId(target.getId());
            dto.setTargetAccountNumber(target.getAccountNumber());
        }
        dto.setTransactionType(entity.getTransactionType());
        dto.setAmount(entity.getAmount());
        dto.setErrorCode(entity.getErrorCode());
        dto.setErrorMessage(entity.getErrorMessage());
        dto.setFailedAt(entity.getFailedAt());
        return dto;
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

    public String getSourceAccountNumber() {
        return sourceAccountNumber;
    }

    public void setSourceAccountNumber(String sourceAccountNumber) {
        this.sourceAccountNumber = sourceAccountNumber;
    }

    public Long getTargetAccountId() {
        return targetAccountId;
    }

    public void setTargetAccountId(Long targetAccountId) {
        this.targetAccountId = targetAccountId;
    }

    public String getTargetAccountNumber() {
        return targetAccountNumber;
    }

    public void setTargetAccountNumber(String targetAccountNumber) {
        this.targetAccountNumber = targetAccountNumber;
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

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public OffsetDateTime getFailedAt() {
        return failedAt;
    }

    public void setFailedAt(OffsetDateTime failedAt) {
        this.failedAt = failedAt;
    }
}
