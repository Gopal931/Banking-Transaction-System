package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;


// Per-item response DTO for a processed batch transaction item.

@JsonInclude(JsonInclude.Include.NON_NULL)
public class BatchTransactionItemResponse {

    private int itemIndex;
    private BatchTransactionType transactionType;
    private BatchItemStatus status;
    private String transactionReference;
    private TransactionResponse transaction;
    private String errorCode;
    private String errorMessage;

    public BatchTransactionItemResponse() {
    }

    public BatchTransactionItemResponse(int itemIndex, BatchTransactionType transactionType, BatchItemStatus status,
                                        String transactionReference, TransactionResponse transaction,
                                        String errorCode, String errorMessage) {
        this.itemIndex = itemIndex;
        this.transactionType = transactionType;
        this.status = status;
        this.transactionReference = transactionReference;
        this.transaction = transaction;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    public static BatchTransactionItemResponse success(int itemIndex, BatchTransactionType transactionType,
                                                       TransactionResponse transaction) {
        String ref = transaction != null ? transaction.getTransactionReference() : null;
        return new BatchTransactionItemResponse(
                itemIndex, transactionType, BatchItemStatus.SUCCESS, ref, transaction, null, null);
    }

    public static BatchTransactionItemResponse failure(int itemIndex, BatchTransactionType transactionType,
                                                       String errorCode, String errorMessage) {
        return new BatchTransactionItemResponse(
                itemIndex, transactionType, BatchItemStatus.FAILED, null, null, errorCode, errorMessage);
    }

    public int getItemIndex() {
        return itemIndex;
    }

    public void setItemIndex(int itemIndex) {
        this.itemIndex = itemIndex;
    }

    public BatchTransactionType getTransactionType() {
        return transactionType;
    }

    public void setTransactionType(BatchTransactionType transactionType) {
        this.transactionType = transactionType;
    }

    public BatchItemStatus getStatus() {
        return status;
    }

    public void setStatus(BatchItemStatus status) {
        this.status = status;
    }

    public String getTransactionReference() {
        return transactionReference;
    }

    public void setTransactionReference(String transactionReference) {
        this.transactionReference = transactionReference;
    }

    public TransactionResponse getTransaction() {
        return transaction;
    }

    public void setTransaction(TransactionResponse transaction) {
        this.transaction = transaction;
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
}
