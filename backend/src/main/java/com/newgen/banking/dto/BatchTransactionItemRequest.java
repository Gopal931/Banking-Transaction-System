package com.newgen.banking.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Request DTO representing a single transaction item in a batch request.
 * For DEPOSIT and WITHDRAWAL, sourceAccountId identifies the target/source account.
 * For TRANSFER, both sourceAccountId and targetAccountId are required.
 */
public class BatchTransactionItemRequest {

    @NotNull(message = "Transaction type is required")
    private BatchTransactionType transactionType;

    @NotNull(message = "Source account ID is required")
    private Long sourceAccountId;

    private Long targetAccountId;

    @NotNull(message = "Amount is required")
    @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
    @Digits(integer = 17, fraction = 2, message = "Amount must have at most 17 integer digits and 2 decimal places")
    private BigDecimal amount;

    @Size(max = 255, message = "Description must not exceed 255 characters")
    private String description;

    public BatchTransactionItemRequest() {
    }

    public BatchTransactionItemRequest(BatchTransactionType transactionType, Long sourceAccountId,
                                       Long targetAccountId, BigDecimal amount, String description) {
        this.transactionType = transactionType;
        this.sourceAccountId = sourceAccountId;
        this.targetAccountId = targetAccountId;
        this.amount = amount;
        this.description = description;
    }

    @AssertTrue(message = "Target account ID is required for TRANSFER")
    public boolean isTargetAccountPresentForTransfer() {
        if (transactionType == BatchTransactionType.TRANSFER) {
            return targetAccountId != null;
        }
        return true;
    }

    public BatchTransactionType getTransactionType() {
        return transactionType;
    }

    public void setTransactionType(BatchTransactionType transactionType) {
        this.transactionType = transactionType;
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

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
