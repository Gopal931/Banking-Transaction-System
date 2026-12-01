package com.newgen.banking.service;

import com.newgen.banking.dto.CustomerRequest;
import com.newgen.banking.dto.CustomerResponse;
import com.newgen.banking.dto.PagedResponse;
import com.newgen.banking.exception.DuplicateEmailException;
import com.newgen.banking.exception.InvalidRequestException;
import com.newgen.banking.exception.ResourceNotFoundException;
import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.Customer;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.CustomerRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class CustomerService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final String STATUS_NOT_INVITED = "NOT_INVITED";

    private final CustomerRepository customerRepository;
    private final AppUserRepository appUserRepository;

    public CustomerService(CustomerRepository customerRepository, AppUserRepository appUserRepository) {
        this.customerRepository = customerRepository;
        this.appUserRepository = appUserRepository;
    }

    @Transactional
    public CustomerResponse registerCustomer(CustomerRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();

        if (customerRepository.findByEmail(normalizedEmail).isPresent()) {
            throw new DuplicateEmailException("A customer with email '" + normalizedEmail + "' already exists");
        }
        if (appUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateEmailException("A user with email '" + normalizedEmail + "' already exists");
        }

        OffsetDateTime now = OffsetDateTime.now();
        Customer customer = new Customer();
        customer.setFirstName(request.getFirstName().trim());
        customer.setLastName(request.getLastName().trim());
        customer.setEmail(normalizedEmail);
        customer.setPhone(request.getPhone().trim());
        customer.setStatus("ACTIVE");
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);

        Customer savedCustomer = customerRepository.save(customer);
        return CustomerResponse.fromEntity(savedCustomer, STATUS_NOT_INVITED);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomerById(Long id) {
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + id));
        String onlineStatus = appUserRepository.findByCustomerId(id)
                .map(AppUser::getStatus)
                .orElse(STATUS_NOT_INVITED);
        return CustomerResponse.fromEntity(customer, onlineStatus);
    }

    @Transactional(readOnly = true)
    public List<CustomerResponse> getAllCustomers() {
        List<Customer> customers = customerRepository.findAll();
        Map<Long, String> statusByCustomerId = resolveOnlineStatuses(customers);
        return customers.stream()
                .map(c -> CustomerResponse.fromEntity(c, statusByCustomerId.getOrDefault(c.getId(), STATUS_NOT_INVITED)))
                .toList();
    }

    @Transactional(readOnly = true)
    public PagedResponse<CustomerResponse> searchCustomers(String search, int page, int size) {
        if (page < 0) {
            throw new InvalidRequestException("Page number must be zero or positive");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        String normalizedSearch = (search != null && !search.isBlank()) ? search.trim() : null;
        Pageable pageable = PageRequest.of(
                page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<Customer> customerPage = customerRepository.searchCustomers(normalizedSearch, pageable);
        Map<Long, String> statusByCustomerId = resolveOnlineStatuses(customerPage.getContent());
        Page<CustomerResponse> customers = customerPage.map(
                c -> CustomerResponse.fromEntity(c, statusByCustomerId.getOrDefault(c.getId(), STATUS_NOT_INVITED)));
        return PagedResponse.fromPage(customers);
    }

    /**
     * Updates permitted profile fields for an existing customer.
     *
     * @param id      Customer ID
     * @param request Validated update request
     * @return Updated CustomerResponse DTO
     */
    @Transactional
    public CustomerResponse updateCustomer(Long id, CustomerRequest request) {
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + id));

        String normalizedEmail = request.getEmail().trim().toLowerCase();
        customerRepository.findByEmail(normalizedEmail).ifPresent(existing -> {
            if (!existing.getId().equals(id)) {
                throw new DuplicateEmailException("A customer with email '" + normalizedEmail + "' already exists");
            }
        });
        appUserRepository.findByEmailIgnoreCase(normalizedEmail).ifPresent(existingUser -> {
            Long linkedCustomerId = existingUser.getCustomer() != null ? existingUser.getCustomer().getId() : null;
            if (!id.equals(linkedCustomerId)) {
                throw new DuplicateEmailException("A user with email '" + normalizedEmail + "' already exists");
            }
        });

        customer.setFirstName(request.getFirstName().trim());
        customer.setLastName(request.getLastName().trim());
        customer.setEmail(normalizedEmail);
        customer.setPhone(request.getPhone().trim());
        customer.setUpdatedAt(OffsetDateTime.now());

        Customer updatedCustomer = customerRepository.save(customer);
        String onlineStatus = appUserRepository.findByCustomerId(id)
                .map(appUser -> {
                    appUser.setEmail(normalizedEmail);
                    appUserRepository.save(appUser);
                    return appUser.getStatus();
                })
                .orElse(STATUS_NOT_INVITED);
        return CustomerResponse.fromEntity(updatedCustomer, onlineStatus);
    }

    private Map<Long, String> resolveOnlineStatuses(List<Customer> customers) {
        List<Long> ids = customers.stream().map(Customer::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return appUserRepository.findByCustomerIdIn(ids).stream()
                .filter(u -> u.getCustomer() != null && u.getCustomer().getId() != null)
                .collect(Collectors.toMap(
                        u -> u.getCustomer().getId(),
                        AppUser::getStatus,
                        (first, second) -> first
                ));
    }
}
