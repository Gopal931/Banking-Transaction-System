package com.newgen.banking.controller;

import com.newgen.banking.dto.FailedTransactionResponse;
import com.newgen.banking.dto.PagedResponse;
import com.newgen.banking.exception.UnauthorizedException;
import com.newgen.banking.security.AuthenticatedUserPrincipal;
import com.newgen.banking.service.FailedTransactionService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only REST endpoints for viewing recorded failed transaction attempts.
 */
@RestController
public class FailedTransactionController {

    private final FailedTransactionService failedTransactionService;

    public FailedTransactionController(FailedTransactionService failedTransactionService) {
        this.failedTransactionService = failedTransactionService;
    }

    @GetMapping("/api/admin/failed-transactions")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PagedResponse<FailedTransactionResponse>> searchAdminFailedTransactions(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String transactionType,
            @RequestParam(required = false) String errorCode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(
                failedTransactionService.searchFailedTransactions(search, transactionType, errorCode, page, size));
    }

    @GetMapping("/api/customers/me/failed-transactions")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<PagedResponse<FailedTransactionResponse>> getMyFailedTransactions(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestParam(required = false) String transactionType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (principal == null || principal.getCustomerId() == null) {
            throw new UnauthorizedException("Customer identity is required");
        }
        return ResponseEntity.ok(
                failedTransactionService.getCustomerFailedTransactions(
                        principal.getCustomerId(), transactionType, page, size));
    }
}
