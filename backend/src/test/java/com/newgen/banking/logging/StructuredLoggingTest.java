package com.newgen.banking.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.exception.TransactionTimeoutException;
import com.newgen.banking.service.ConcurrentTransactionProcessor;
import com.newgen.banking.service.FailedTransactionService;
import com.newgen.banking.service.IdempotentTransactionService;
import com.newgen.banking.service.TransactionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.io.UrlResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.math.BigDecimal;
import java.net.URL;
import java.time.OffsetDateTime;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StructuredLoggingTest {

    private Logger idempotentLogger;
    private ListAppender<ILoggingEvent> listAppender;
    private ExecutorService singleWorkerPool;

    @BeforeEach
    void setUp() {
        MDC.clear();
        idempotentLogger = (Logger) LoggerFactory.getLogger(IdempotentTransactionService.class);
        listAppender = new ListAppender<>();
        listAppender.start();
        idempotentLogger.addAppender(listAppender);
        singleWorkerPool = Executors.newSingleThreadExecutor(r -> new Thread(r, "transaction-worker-test"));
    }

    @AfterEach
    void tearDown() {
        idempotentLogger.detachAppender(listAppender);
        MDC.clear();
        if (singleWorkerPool != null) {
            singleWorkerPool.shutdownNow();
        }
    }

    @Test
    @DisplayName("1. Spring Boot Logstash structured JSON console logging is configured in base and prod properties")
    void testStructuredJsonLoggingConfigured() throws Exception {
        Properties baseProps = loadMainResourceProperties("application.properties");
        Properties prodProps = loadMainResourceProperties("application-prod.properties");

        assertThat(baseProps.getProperty("logging.structured.format.console")).isEqualTo("logstash");
        assertThat(prodProps.getProperty("logging.structured.format.console")).isEqualTo("logstash");
    }

    @Test
    @DisplayName("2. Logs required structured fields for SUCCESS, REPLAYED, CONFLICT, and FAILED without sensitive data")
    void testStructuredLogFieldsForOutcomesAndNoSensitiveData() {
        TransactionService txService = mock(TransactionService.class);
        FailedTransactionService failedService = mock(FailedTransactionService.class);
        ConcurrentTransactionProcessor processor = new ConcurrentTransactionProcessor(singleWorkerPool);
        IdempotentTransactionService service =
                new IdempotentTransactionService(txService, processor, failedService);

        TransactionResponse createdDeposit = new TransactionResponse(
                10L, "TXN-20261130-SUCCESS-1", null, 42L, "DEPOSIT",
                new BigDecimal("250.00"), "USD", "SUCCESS", "Account Deposit",
                new BigDecimal("1250.00"), OffsetDateTime.now());

        when(txService.findByIdempotencyKey("key-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(createdDeposit));
        when(txService.deposit(any(DepositRequest.class), eq("key-1"))).thenReturn(createdDeposit);

        // 1) SUCCESS
        service.deposit(new DepositRequest(42L, new BigDecimal("250.00"), "Account Deposit"), "key-1");

        // 2) REPLAYED
        service.deposit(new DepositRequest(42L, new BigDecimal("250.00"), "Account Deposit"), "key-1");

        // 3) CONFLICT
        assertThatThrownBy(() -> service.deposit(
                new DepositRequest(42L, new BigDecimal("999.00"), "Account Deposit"), "key-1"))
                .isInstanceOf(RuntimeException.class);

        // 4) FAILED (INSUFFICIENT_FUNDS)
        when(txService.withdraw(any(WithdrawRequest.class), eq(null)))
                .thenThrow(new InsufficientFundsException(
                        "Insufficient funds in account ACCT-SECRET-9999 (available: 10.00, password=secret)"));
        assertThatThrownBy(() -> service.withdraw(
                new WithdrawRequest(42L, new BigDecimal("500.00"), "Withdraw"), null))
                .isInstanceOf(InsufficientFundsException.class);

        List<ILoggingEvent> events = listAppender.list;
        assertThat(events).hasSize(4);

        ILoggingEvent successEvent = events.get(0);
        assertThat(successEvent.getMDCPropertyMap())
                .containsEntry("operation", "DEPOSIT")
                .containsEntry("accountId", "42")
                .containsEntry("txRef", "TXN-20261130-SUCCESS-1")
                .containsEntry("result", "SUCCESS")
                .containsKey("durationMs");

        ILoggingEvent replayEvent = events.get(1);
        assertThat(replayEvent.getMDCPropertyMap())
                .containsEntry("operation", "DEPOSIT")
                .containsEntry("txRef", "TXN-20261130-SUCCESS-1")
                .containsEntry("result", "REPLAYED")
                .containsKey("durationMs");

        ILoggingEvent conflictEvent = events.get(2);
        assertThat(conflictEvent.getMDCPropertyMap())
                .containsEntry("operation", "DEPOSIT")
                .containsEntry("result", "CONFLICT")
                .containsEntry("errorCategory", "ACCOUNT_CONFLICT");

        ILoggingEvent failedEvent = events.get(3);
        assertThat(failedEvent.getMDCPropertyMap())
                .containsEntry("operation", "WITHDRAWAL")
                .containsEntry("accountId", "42")
                .containsEntry("result", "FAILED")
                .containsEntry("errorCategory", "INSUFFICIENT_FUNDS")
                .containsKey("durationMs");

        assertThat(events).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("ACCT-SECRET-9999");
            assertThat(event.getFormattedMessage()).doesNotContain("password=secret");
            assertThat(event.getFormattedMessage()).doesNotContain("key-1");
        });
    }

    @Test
    @DisplayName("3. MDC propagates to worker thread, restores previous worker MDC, and preserves caller MDC")
    void testMdcPropagationAndThreadReuseIsolation() {
        ConcurrentTransactionProcessor processor = new ConcurrentTransactionProcessor(singleWorkerPool);

        // Seed unrelated caller MDC and ensure it survives and reaches worker
        MDC.put("requestId", "req-abc-123");
        MDC.put("operation", "DEPOSIT");
        AtomicReference<Map<String, String>> workerMdcDuringCall = new AtomicReference<>();

        String result = processor.execute(() -> {
            workerMdcDuringCall.set(MDC.getCopyOfContextMap());
            MDC.put("leakedKey", "should-be-cleared");
            return "OK";
        });

        assertThat(result).isEqualTo("OK");
        assertThat(workerMdcDuringCall.get())
                .containsEntry("requestId", "req-abc-123")
                .containsEntry("operation", "DEPOSIT");

        // Second execution on the exact same reused worker thread without caller MDC
        MDC.clear();
        AtomicReference<Map<String, String>> secondWorkerMdc = new AtomicReference<>();
        processor.execute(() -> {
            secondWorkerMdc.set(MDC.getCopyOfContextMap());
            return "OK-2";
        });

        assertThat(secondWorkerMdc.get()).isNullOrEmpty();
    }

    @Test
    @DisplayName("4. Timeout logs TIMEOUT_UNCERTAIN and executor rejection logs EXECUTOR_SATURATED")
    void testTimeoutAndExecutorRejectionLogging() {
        TransactionService txService = mock(TransactionService.class);
        FailedTransactionService failedService = mock(FailedTransactionService.class);
        ConcurrentTransactionProcessor processor = mock(ConcurrentTransactionProcessor.class);
        IdempotentTransactionService service =
                new IdempotentTransactionService(txService, processor, failedService);

        when(processor.execute(any()))
                .thenThrow(new TransactionTimeoutException("Timed out", new TimeoutException("Timeout")))
                .thenThrow(new RejectedExecutionException("Saturated"));

        assertThatThrownBy(() -> service.deposit(new DepositRequest(7L, new BigDecimal("10.00"), "Dep"), null))
                .isInstanceOf(TransactionTimeoutException.class);
        assertThatThrownBy(() -> service.deposit(new DepositRequest(7L, new BigDecimal("10.00"), "Dep"), null))
                .isInstanceOf(RejectedExecutionException.class);

        List<ILoggingEvent> events = listAppender.list;
        assertThat(events).hasSize(2);
        assertThat(events.get(0).getMDCPropertyMap())
                .containsEntry("result", "TIMEOUT_UNCERTAIN")
                .containsEntry("errorCategory", "TIMEOUT");
        assertThat(events.get(1).getMDCPropertyMap())
                .containsEntry("result", "FAILED")
                .containsEntry("errorCategory", "EXECUTOR_SATURATED");
    }

    private Properties loadMainResourceProperties(String filename) throws Exception {
        Enumeration<URL> urls = getClass().getClassLoader().getResources(filename);
        while (urls.hasMoreElements()) {
            URL url = urls.nextElement();
            String urlText = url.toString();
            if (urlText.contains("/target/classes/") || urlText.contains("\\target\\classes\\")) {
                return PropertiesLoaderUtils.loadProperties(new UrlResource(url));
            }
        }
        throw new IllegalStateException("Main resource not found on classpath: " + filename);
    }
}
