package com.newgen.banking.exception;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("1. RejectedExecutionException returns 503 Service Unavailable with safe generic message")
    void testRejectedExecutionReturns503() throws Exception {
        mockMvc.perform(get("/test/rejected"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"))
                .andExpect(jsonPath("$.message").value("Transaction service is currently busy. Please retry later."))
                .andExpect(jsonPath("$.message").value(not(containsString("ThreadPoolExecutor"))));
    }

    @Test
    @DisplayName("2. TransactionTimeoutException returns 504 Gateway Timeout with safe generic message")
    void testProcessorTimeoutReturns504() throws Exception {
        mockMvc.perform(get("/test/timeout"))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.status").value(504))
                .andExpect(jsonPath("$.error").value("Gateway Timeout"))
                .andExpect(jsonPath("$.message").value(
                        "Transaction processing timed out. Please check transaction status before retrying."))
                .andExpect(jsonPath("$.message").value(not(containsString("jdbc:postgresql"))));
    }

    @Test
    @DisplayName("3. Existing domain exception mappings remain unchanged (404, 409, 400)")
    void testExistingDomainExceptionsUnchanged() throws Exception {
        mockMvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Account not found"));

        mockMvc.perform(get("/test/duplicate-email"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Email already exists"));

        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Account is frozen"));

        mockMvc.perform(get("/test/insufficient-funds"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Insufficient funds"));

        mockMvc.perform(get("/test/invalid-request"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid transfer request"));
    }

    @Test
    @DisplayName("4. Generic IllegalStateException returns HTTP 500, never 504")
    void testGenericIllegalStateReturns500Not504() throws Exception {
        mockMvc.perform(get("/test/illegal-state"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.message").value(not(containsString("interrupted"))));
    }

    @Test
    @DisplayName("5. ConstraintViolationException returns 400 Bad Request")
    void testConstraintViolationReturns400() throws Exception {
        mockMvc.perform(get("/test/constraint-violation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"));
    }

    @Test
    @DisplayName("6. MissingServletRequestParameterException returns 400 Bad Request")
    void testMissingRequestParameterReturns400() throws Exception {
        mockMvc.perform(get("/test/missing-param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Required request parameter is missing"));
    }

    @Test
    @DisplayName("7. MethodArgumentTypeMismatchException returns 400 Bad Request")
    void testMethodArgumentTypeMismatchReturns400() throws Exception {
        mockMvc.perform(get("/test/type-mismatch/not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Invalid request parameter or path variable"));
    }

    @Test
    @DisplayName("8. DataIntegrityViolationException returns 409 Conflict without exposing SQL or constraint details")
    void testDataIntegrityViolationReturns409Safely() throws Exception {
        mockMvc.perform(get("/test/data-integrity"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Request conflicts with existing data"))
                .andExpect(jsonPath("$.message").value(not(containsString("uq_transaction_idempotency_key"))))
                .andExpect(jsonPath("$.message").value(not(containsString("INSERT INTO"))))
                .andExpect(jsonPath("$.message").value(not(containsString("jdbc:"))));
    }

    @Test
    @DisplayName("9. Unexpected checked Exception returns 500 Internal Server Error without leaking details")
    void testUnexpectedCheckedExceptionReturns500Safely() throws Exception {
        mockMvc.perform(get("/test/unexpected-exception"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.message").value(not(containsString("password=secret"))))
                .andExpect(jsonPath("$.message").value(not(containsString("SELECT *"))));
    }

    @RestController
    private static class StubController {

        @GetMapping("/test/rejected")
        void rejected() {
            throw new RejectedExecutionException("Task java.util.concurrent.FutureTask@123 rejected from ThreadPoolExecutor");
        }

        @GetMapping("/test/timeout")
        void timeout() {
            throw new TransactionTimeoutException(
                    "Transaction execution timed out after 60000 ms (jdbc:postgresql://internal)",
                    new TimeoutException("Timed out"));
        }

        @GetMapping("/test/not-found")
        void notFound() {
            throw new ResourceNotFoundException("Account not found");
        }

        @GetMapping("/test/duplicate-email")
        void duplicateEmail() {
            throw new DuplicateEmailException("Email already exists");
        }

        @GetMapping("/test/conflict")
        void conflict() {
            throw new ConflictException("Account is frozen");
        }

        @GetMapping("/test/insufficient-funds")
        void insufficientFunds() {
            throw new InsufficientFundsException("Insufficient funds");
        }

        @GetMapping("/test/invalid-request")
        void invalidRequest() {
            throw new InvalidRequestException("Invalid transfer request");
        }

        @GetMapping("/test/illegal-state")
        void illegalState() {
            throw new IllegalStateException("Transaction execution was interrupted");
        }

        @GetMapping("/test/constraint-violation")
        void constraintViolation() {
            throw new ConstraintViolationException("Internal constraint detail", Set.of());
        }

        @GetMapping("/test/missing-param")
        void missingParam(@RequestParam("accountId") Long accountId) {
        }

        @GetMapping("/test/type-mismatch/{id}")
        void typeMismatch(@PathVariable("id") Long id) {
        }

        @GetMapping("/test/data-integrity")
        void dataIntegrity() {
            throw new DataIntegrityViolationException(
                    "could not execute statement [ERROR: duplicate key value violates unique constraint uq_transaction_idempotency_key] [INSERT INTO bank_transaction ... jdbc:postgresql://localhost:5432]");
        }

        @GetMapping("/test/unexpected-exception")
        void unexpectedException() throws Exception {
            throw new Exception("Internal failure: SELECT * FROM customer WHERE password=secret");
        }
    }
}
