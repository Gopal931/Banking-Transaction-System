package com.newgen.banking.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BatchTransactionDtoValidationTest {

    private static Validator validator;

    @BeforeAll
    static void initValidator() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @Test
    @DisplayName("Valid DEPOSIT, WITHDRAWAL, and TRANSFER batch items pass validation")
    void testValidBatchItemsPassValidation() {
        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("100.00"), "Salary"),
                new BatchTransactionItemRequest(BatchTransactionType.WITHDRAWAL, 1L, null, new BigDecimal("50.00"), "ATM"),
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, 1L, 2L, new BigDecimal("25.50"), "Savings")
        ));

        Set<ConstraintViolation<BatchTransactionRequest>> violations = validator.validate(request);
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("Null or empty batch items list fails validation")
    void testNullAndEmptyBatchFailsValidation() {
        assertThat(validator.validate(new BatchTransactionRequest(null))).isNotEmpty();
        assertThat(validator.validate(new BatchTransactionRequest(List.of()))).isNotEmpty();
    }

    @Test
    @DisplayName("Batch exceeding 100 items fails validation")
    void testBatchOverMaxSizeFailsValidation() {
        List<BatchTransactionItemRequest> items = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            items.add(new BatchTransactionItemRequest(
                    BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("10.00"), "Item " + i));
        }

        Set<ConstraintViolation<BatchTransactionRequest>> violations =
                validator.validate(new BatchTransactionRequest(items));
        assertThat(violations).isNotEmpty();
        assertThat(violations).anyMatch(v -> v.getMessage().contains("100"));
    }

    @Test
    @DisplayName("Null element inside items list fails validation")
    void testNullElementInItemsFailsValidation() {
        BatchTransactionRequest request = new BatchTransactionRequest(Collections.singletonList(null));

        Set<ConstraintViolation<BatchTransactionRequest>> violations = validator.validate(request);
        assertThat(violations).isNotEmpty();
    }

    @Test
    @DisplayName("TRANSFER without targetAccountId fails validation")
    void testTransferWithoutTargetAccountIdFailsValidation() {
        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(BatchTransactionType.TRANSFER, 1L, null, new BigDecimal("50.00"), "Missing target")
        ));

        Set<ConstraintViolation<BatchTransactionRequest>> violations = validator.validate(request);
        assertThat(violations).isNotEmpty();
        assertThat(violations).anyMatch(v -> v.getMessage().contains("Target account ID is required for TRANSFER"));
    }

    @Test
    @DisplayName("Invalid amount, missing required fields, and oversized description fail cascading @Valid validation")
    void testInvalidItemFieldsFailValidation() {
        String longDescription = "x".repeat(256);
        BatchTransactionRequest request = new BatchTransactionRequest(List.of(
                new BatchTransactionItemRequest(null, null, null, new BigDecimal("0.00"), longDescription),
                new BatchTransactionItemRequest(BatchTransactionType.DEPOSIT, 1L, null, new BigDecimal("10.123"), "Too many decimals")
        ));

        Set<ConstraintViolation<BatchTransactionRequest>> violations = validator.validate(request);
        assertThat(violations).hasSizeGreaterThanOrEqualTo(5);
    }

    @Test
    @DisplayName("BatchTransactionItemResponse factory helpers populate SUCCESS and FAILED fields cleanly")
    void testItemResponseFactoryHelpers() {
        TransactionResponse tx = new TransactionResponse(
                10L, "TXN-20261129-123456", null, 1L, "DEPOSIT",
                new BigDecimal("100.00"), "USD", "SUCCESS", "Deposit", new BigDecimal("1100.00"), OffsetDateTime.now());

        BatchTransactionItemResponse success = BatchTransactionItemResponse.success(0, BatchTransactionType.DEPOSIT, tx);
        assertThat(success.getItemIndex()).isZero();
        assertThat(success.getStatus()).isEqualTo(BatchItemStatus.SUCCESS);
        assertThat(success.getTransactionReference()).isEqualTo("TXN-20261129-123456");
        assertThat(success.getTransaction()).isSameAs(tx);
        assertThat(success.getErrorCode()).isNull();
        assertThat(success.getErrorMessage()).isNull();

        BatchTransactionItemResponse failure = BatchTransactionItemResponse.failure(
                1, BatchTransactionType.WITHDRAWAL, "INSUFFICIENT_FUNDS", "Insufficient funds in account");
        assertThat(failure.getItemIndex()).isEqualTo(1);
        assertThat(failure.getStatus()).isEqualTo(BatchItemStatus.FAILED);
        assertThat(failure.getTransactionReference()).isNull();
        assertThat(failure.getTransaction()).isNull();
        assertThat(failure.getErrorCode()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(failure.getErrorMessage()).isEqualTo("Insufficient funds in account");
    }
}
