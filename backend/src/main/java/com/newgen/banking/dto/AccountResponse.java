package com.newgen.banking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.newgen.banking.model.Account;
import com.newgen.banking.model.Customer;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AccountResponse {

    private Long id;
    private Long customerId;
    private String customerName;
    private String customerEmail;
    private String accountNumber;
    private String accountType;
    private BigDecimal balance;
    private String currency;
    private String status;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public AccountResponse() {
    }

    public AccountResponse(Long id, Long customerId, String accountNumber, String accountType,
                           BigDecimal balance, String currency, String status,
                           OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        this(id, customerId, null, null, accountNumber, accountType, balance, currency, status, createdAt, updatedAt);
    }

    public AccountResponse(Long id, Long customerId, String customerName, String customerEmail,
                           String accountNumber, String accountType, BigDecimal balance,
                           String currency, String status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        this.id = id;
        this.customerId = customerId;
        this.customerName = customerName;
        this.customerEmail = customerEmail;
        this.accountNumber = accountNumber;
        this.accountType = accountType;
        this.balance = balance;
        this.currency = currency;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static AccountResponse fromEntity(Account account) {
        Customer customer = account.getCustomer();
        String fullName = null;
        String email = null;
        Long customerId = null;
        if (customer != null) {
            customerId = customer.getId();
            String first = customer.getFirstName() != null ? customer.getFirstName().trim() : "";
            String last = customer.getLastName() != null ? customer.getLastName().trim() : "";
            String combined = (first + " " + last).trim();
            fullName = combined.isEmpty() ? null : combined;
            email = customer.getEmail();
        }
        return new AccountResponse(
                account.getId(),
                customerId,
                fullName,
                email,
                account.getAccountNumber(),
                account.getAccountType(),
                account.getBalance(),
                account.getCurrency(),
                account.getStatus(),
                account.getCreatedAt(),
                account.getUpdatedAt()
        );
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public String getCustomerEmail() {
        return customerEmail;
    }

    public void setCustomerEmail(String customerEmail) {
        this.customerEmail = customerEmail;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
