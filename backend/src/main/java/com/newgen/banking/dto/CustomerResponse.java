package com.newgen.banking.dto;

import com.newgen.banking.model.Customer;

import java.time.OffsetDateTime;

public class CustomerResponse {

    private Long id;
    private String firstName;
    private String lastName;
    private String email;
    private String phone;
    private String status;
    private String onlineBankingStatus;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public CustomerResponse() {
    }

    public CustomerResponse(Long id, String firstName, String lastName, String email,
                            String phone, String status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        this(id, firstName, lastName, email, phone, status, null, createdAt, updatedAt);
    }

    public CustomerResponse(Long id, String firstName, String lastName, String email,
                            String phone, String status, String onlineBankingStatus,
                            OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        this.id = id;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.phone = phone;
        this.status = status;
        this.onlineBankingStatus = onlineBankingStatus;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static CustomerResponse fromEntity(Customer customer) {
        return fromEntity(customer, null);
    }

    public static CustomerResponse fromEntity(Customer customer, String onlineBankingStatus) {
        return new CustomerResponse(
                customer.getId(),
                customer.getFirstName(),
                customer.getLastName(),
                customer.getEmail(),
                customer.getPhone(),
                customer.getStatus(),
                onlineBankingStatus,
                customer.getCreatedAt(),
                customer.getUpdatedAt()
        );
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getOnlineBankingStatus() {
        return onlineBankingStatus;
    }

    public void setOnlineBankingStatus(String onlineBankingStatus) {
        this.onlineBankingStatus = onlineBankingStatus;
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
