package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;


 // Aggregated response DTO returned after concurrent batch transaction processing.

@JsonInclude(JsonInclude.Include.NON_NULL)
public class BatchTransactionResponse {

    private int totalItems;
    private int successCount;
    private int failedCount;
    private List<BatchTransactionItemResponse> results;

    public BatchTransactionResponse() {
    }

    public BatchTransactionResponse(int totalItems, int successCount, int failedCount,
                                    List<BatchTransactionItemResponse> results) {
        this.totalItems = totalItems;
        this.successCount = successCount;
        this.failedCount = failedCount;
        this.results = results;
    }

    public int getTotalItems() {
        return totalItems;
    }

    public void setTotalItems(int totalItems) {
        this.totalItems = totalItems;
    }

    public int getSuccessCount() {
        return successCount;
    }

    public void setSuccessCount(int successCount) {
        this.successCount = successCount;
    }

    public int getFailedCount() {
        return failedCount;
    }

    public void setFailedCount(int failedCount) {
        this.failedCount = failedCount;
    }

    public List<BatchTransactionItemResponse> getResults() {
        return results;
    }

    public void setResults(List<BatchTransactionItemResponse> results) {
        this.results = results;
    }
}
