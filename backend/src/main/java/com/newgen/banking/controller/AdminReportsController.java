package com.newgen.banking.controller;

import com.newgen.banking.dto.AdminReportsResponse.CustomerTransactionHistoryItem;
import com.newgen.banking.dto.AdminReportsResponse.DailyTransactionTypeItem;
import com.newgen.banking.dto.AdminReportsResponse.FailedReasonSummaryItem;
import com.newgen.banking.dto.AdminReportsResponse.HighActivityAccountItem;
import com.newgen.banking.dto.AdminReportsResponse.TopAccountVolumeItem;
import com.newgen.banking.service.AdminReportsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Read-only REST controller for Admin SQL Reports ({@code /api/admin/reports/**}).
 */
@RestController
@RequestMapping("/api/admin/reports")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReportsController {

    private final AdminReportsService adminReportsService;

    public AdminReportsController(AdminReportsService adminReportsService) {
        this.adminReportsService = adminReportsService;
    }

    @GetMapping("/top-accounts")
    public ResponseEntity<List<TopAccountVolumeItem>> getTopAccounts() {
        return ResponseEntity.ok(adminReportsService.getTopAccountsByVolume());
    }

    @GetMapping("/failed-by-reason")
    public ResponseEntity<List<FailedReasonSummaryItem>> getFailedByReason() {
        return ResponseEntity.ok(adminReportsService.getFailedTransactionsByReason());
    }

    @GetMapping("/daily-by-type")
    public ResponseEntity<List<DailyTransactionTypeItem>> getDailyByType(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ResponseEntity.ok(adminReportsService.getDailyTransactionsByType(startDate, endDate));
    }

    @GetMapping("/high-activity-accounts")
    public ResponseEntity<List<HighActivityAccountItem>> getHighActivityAccounts(
            @RequestParam(defaultValue = "5") long minTransactions) {
        return ResponseEntity.ok(adminReportsService.getHighActivityAccounts(minTransactions));
    }

    @GetMapping("/customer-history/{customerId}")
    public ResponseEntity<List<CustomerTransactionHistoryItem>> getCustomerHistory(
            @PathVariable Long customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ResponseEntity.ok(
                adminReportsService.getCustomerTransactionHistory(customerId, startDate, endDate));
    }
}
