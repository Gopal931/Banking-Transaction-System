package com.newgen.banking.service;

import com.newgen.banking.dto.AdminReportsResponse.CustomerTransactionHistoryItem;
import com.newgen.banking.dto.AdminReportsResponse.DailyTransactionTypeItem;
import com.newgen.banking.dto.AdminReportsResponse.FailedReasonSummaryItem;
import com.newgen.banking.dto.AdminReportsResponse.HighActivityAccountItem;
import com.newgen.banking.dto.AdminReportsResponse.TopAccountVolumeItem;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.repository.AdminReportsRepository;
import com.newgen.banking.repository.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;

/**
 * Read-only service backing the Admin SQL Reports API.
 */
@Service
public class AdminReportsService {

    private static final OffsetDateTime MIN_TIME = OffsetDateTime.of(1970, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime MAX_TIME = OffsetDateTime.of(9999, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);

    private final AdminReportsRepository adminReportsRepository;
    private final CustomerRepository customerRepository;

    public AdminReportsService(
            AdminReportsRepository adminReportsRepository,
            CustomerRepository customerRepository) {
        this.adminReportsRepository = adminReportsRepository;
        this.customerRepository = customerRepository;
    }

    @Transactional(readOnly = true)
    public List<TopAccountVolumeItem> getTopAccountsByVolume() {
        return nonNullList(adminReportsRepository.fetchTopAccountsByVolume());
    }

    @Transactional(readOnly = true)
    public List<FailedReasonSummaryItem> getFailedTransactionsByReason() {
        return nonNullList(adminReportsRepository.fetchFailedTransactionsByReason());
    }

    @Transactional(readOnly = true)
    public List<DailyTransactionTypeItem> getDailyTransactionsByType(LocalDate startDate, LocalDate endDate) {
        validateDateRange(startDate, endDate);
        return nonNullList(adminReportsRepository.fetchDailyTransactionsByType(
                resolveStart(startDate), resolveEnd(endDate)));
    }

    @Transactional(readOnly = true)
    public List<HighActivityAccountItem> getHighActivityAccounts(long minTransactions) {
        if (minTransactions < 0) {
            throw new InvalidRequestException("minTransactions must be zero or positive");
        }
        return nonNullList(adminReportsRepository.fetchHighActivityAccounts(minTransactions));
    }

    @Transactional(readOnly = true)
    public List<CustomerTransactionHistoryItem> getCustomerTransactionHistory(
            Long customerId,
            LocalDate startDate,
            LocalDate endDate) {
        if (customerId == null || customerId <= 0) {
            throw new InvalidRequestException("customerId must be a positive number");
        }
        validateDateRange(startDate, endDate);
        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException("Customer not found with id: " + customerId);
        }
        return nonNullList(adminReportsRepository.fetchCustomerTransactionHistory(
                customerId, resolveStart(startDate), resolveEnd(endDate)));
    }

    private void validateDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new InvalidRequestException("startDate must not be after endDate");
        }
    }

    private OffsetDateTime resolveStart(LocalDate startDate) {
        return startDate != null ? startDate.atStartOfDay().atOffset(ZoneOffset.UTC) : MIN_TIME;
    }

    private OffsetDateTime resolveEnd(LocalDate endDate) {
        return endDate != null ? endDate.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC) : MAX_TIME;
    }

    private <T> List<T> nonNullList(List<T> items) {
        return items != null ? items : Collections.emptyList();
    }
}
