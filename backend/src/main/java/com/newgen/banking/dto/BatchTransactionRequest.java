package com.newgen.banking.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;


 // Request DTO for submitting a bounded batch of transactions for concurrent execution.

public class BatchTransactionRequest {

    @NotEmpty(message = "Batch items must not be null or empty")
    @Size(max = 100, message = "Batch size must not exceed 100 items")
    @Valid
    private List<@NotNull(message = "Batch item must not be null") BatchTransactionItemRequest> items;

    public BatchTransactionRequest() {
    }

    public BatchTransactionRequest(List<BatchTransactionItemRequest> items) {
        this.items = items;
    }

    public List<BatchTransactionItemRequest> getItems() {
        return items;
    }

    public void setItems(List<BatchTransactionItemRequest> items) {
        this.items = items;
    }
}
