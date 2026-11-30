package com.newgen.banking.exception;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("ThreadPoolExecutor"))));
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
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("jdbc:postgresql"))));
    }

    @Test
    @DisplayName("3. Existing domain exception mappings remain unchanged")
    void testExistingDomainExceptionsUnchanged() throws Exception {
        mockMvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Account not found"));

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
    @DisplayName("4. Generic IllegalStateException and interruption do not become 504")
    void testGenericIllegalStateDoesNotBecome504() {
        assertThatThrownBy(() -> mockMvc.perform(get("/test/illegal-state")))
                .isInstanceOf(ServletException.class)
                .hasCauseInstanceOf(IllegalStateException.class)
                .satisfies(ex -> assertThat(ex.getCause()).isNotInstanceOf(TransactionTimeoutException.class));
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
    }
}
