package com.newgen.banking.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newgen.banking.dto.DepositRequest;
import com.newgen.banking.dto.TransactionResponse;
import com.newgen.banking.dto.WithdrawRequest;
import com.newgen.banking.exception.InsufficientFundsException;
import com.newgen.banking.service.ConcurrentTransactionProcessor;
import com.newgen.banking.service.FailedTransactionService;
import com.newgen.banking.service.IdempotentTransactionService;
import com.newgen.banking.service.TransactionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.UrlResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.math.BigDecimal;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class StructuredFileLoggingTest {

    @Test
    @DisplayName("1. Base and prod properties configure structured JSON file logging and rolling retention")
    void testRollingFileLoggingPropertiesConfigured() throws Exception {
        Properties baseProps = loadMainResourceProperties("application.properties");
        Properties prodProps = loadMainResourceProperties("application-prod.properties");

        assertThat(baseProps.getProperty("logging.structured.format.console")).isEqualTo("logstash");
        assertThat(baseProps.getProperty("logging.structured.format.file")).isEqualTo("logstash");
        assertThat(baseProps.getProperty("logging.file.name")).isEqualTo("${LOG_FILE:logs/banking-backend.log}");
        assertThat(baseProps.getProperty("logging.logback.rollingpolicy.file-name-pattern"))
                .isEqualTo("${LOG_FILE_PATTERN:logs/archive/banking-backend.%d{yyyy-MM-dd}.%i.log.gz}");
        assertThat(baseProps.getProperty("logging.logback.rollingpolicy.max-file-size"))
                .isEqualTo("${LOG_MAX_FILE_SIZE:10MB}");
        assertThat(baseProps.getProperty("logging.logback.rollingpolicy.total-size-cap"))
                .isEqualTo("${LOG_TOTAL_SIZE_CAP:1GB}");
        assertThat(baseProps.getProperty("logging.logback.rollingpolicy.max-history"))
                .isEqualTo("${LOG_MAX_HISTORY:30}");
        assertThat(baseProps.getProperty("logging.logback.rollingpolicy.clean-history-on-start"))
                .isEqualTo("false");

        assertThat(prodProps.getProperty("logging.structured.format.console")).isEqualTo("logstash");
        assertThat(prodProps.getProperty("logging.structured.format.file")).isEqualTo("logstash");
        assertThat(prodProps.getProperty("spring.jpa.show-sql")).isEqualTo("false");
    }

    @Test
    @DisplayName("2. Spring Boot writes valid Logstash JSON records with MDC fields to file and console in TempDir")
    void testStructuredJsonWrittenToTempFileAndConsole(@TempDir Path tempDir, CapturedOutput output)
            throws Exception {
        Path logFile = tempDir.resolve("logs").resolve("banking-backend.log");
        Path archivePattern = tempDir.resolve("logs").resolve("archive")
                .resolve("banking-backend.%d{yyyy-MM-dd}.%i.log.gz");

        ExecutorService workerPool = Executors.newSingleThreadExecutor(r -> new Thread(r, "transaction-worker-filetest"));
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(MinimalLoggingApp.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "spring.main.banner-mode=off",
                        "logging.structured.format.console=logstash",
                        "logging.structured.format.file=logstash",
                        "logging.file.name=" + logFile.toAbsolutePath(),
                        "logging.logback.rollingpolicy.file-name-pattern=" + archivePattern.toAbsolutePath(),
                        "logging.logback.rollingpolicy.max-file-size=10MB",
                        "logging.logback.rollingpolicy.total-size-cap=1GB",
                        "logging.logback.rollingpolicy.max-history=30",
                        "logging.logback.rollingpolicy.clean-history-on-start=false"
                )
                .run()) {

            TransactionService txService = mock(TransactionService.class);
            FailedTransactionService failedService = mock(FailedTransactionService.class);
            ConcurrentTransactionProcessor processor = new ConcurrentTransactionProcessor(workerPool);
            IdempotentTransactionService idempotentService =
                    new IdempotentTransactionService(txService, processor, failedService);

            TransactionResponse depositResponse = new TransactionResponse(
                    1L, "TXN-20261130-FILE-1", null, 42L, "DEPOSIT",
                    new BigDecimal("200.00"), "USD", "SUCCESS", "Account Deposit",
                    new BigDecimal("1200.00"), OffsetDateTime.now());
            when(txService.findByIdempotencyKey("idem-secret-key")).thenReturn(Optional.empty());
            when(txService.deposit(any(DepositRequest.class), eq("idem-secret-key"))).thenReturn(depositResponse);

            idempotentService.deposit(new DepositRequest(42L, new BigDecimal("200.00"), "Account Deposit"),
                    "idem-secret-key");

            when(txService.withdraw(any(WithdrawRequest.class), eq(null)))
                    .thenThrow(new InsufficientFundsException(
                            "Insufficient funds in account ACCT-9999-SECRET (password=topsecret)"));
            assertThatThrownBy(() -> idempotentService.withdraw(
                    new WithdrawRequest(42L, new BigDecimal("500.00"), "Withdraw"), null))
                    .isInstanceOf(InsufficientFundsException.class);
        } finally {
            workerPool.shutdownNow();
        }

        try {
            assertThat(Files.exists(logFile)).isTrue();
            List<String> lines = Files.readAllLines(logFile);
            assertThat(lines).isNotEmpty();

            ObjectMapper mapper = new ObjectMapper();
            List<JsonNode> txEvents = new ArrayList<>();
            for (String line : lines) {
                JsonNode node = mapper.readTree(line);
                assertThat(node.hasNonNull("@timestamp")).isTrue();
                assertThat(node.hasNonNull("level")).isTrue();
                assertThat(node.hasNonNull("thread_name")).isTrue();
                assertThat(node.hasNonNull("logger_name")).isTrue();
                assertThat(node.hasNonNull("message")).isTrue();
                if ("com.newgen.banking.service.IdempotentTransactionService".equals(node.get("logger_name").asText())) {
                    txEvents.add(node);
                }
            }

            assertThat(txEvents).hasSize(2);
            JsonNode successJson = txEvents.get(0);
            assertThat(successJson.get("operation").asText()).isEqualTo("DEPOSIT");
            assertThat(successJson.get("accountId").asText()).isEqualTo("42");
            assertThat(successJson.get("txRef").asText()).isEqualTo("TXN-20261130-FILE-1");
            assertThat(successJson.get("result").asText()).isEqualTo("SUCCESS");
            assertThat(successJson.hasNonNull("durationMs")).isTrue();

            JsonNode failedJson = txEvents.get(1);
            assertThat(failedJson.get("operation").asText()).isEqualTo("WITHDRAWAL");
            assertThat(failedJson.get("accountId").asText()).isEqualTo("42");
            assertThat(failedJson.get("result").asText()).isEqualTo("FAILED");
            assertThat(failedJson.get("errorCategory").asText()).isEqualTo("INSUFFICIENT_FUNDS");
            assertThat(failedJson.hasNonNull("durationMs")).isTrue();

            String fullFileText = Files.readString(logFile);
            assertThat(fullFileText).doesNotContain("ACCT-9999-SECRET");
            assertThat(fullFileText).doesNotContain("topsecret");
            assertThat(fullFileText).doesNotContain("idem-secret-key");

            assertThat(output.getOut()).contains("\"txRef\":\"TXN-20261130-FILE-1\"");
            assertThat(output.getOut()).contains("\"errorCategory\":\"INSUFFICIENT_FUNDS\"");
        } finally {
            Logger rootLogger = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            Appender<ILoggingEvent> fileAppender = rootLogger.getAppender("FILE");
            if (fileAppender != null) {
                fileAppender.stop();
                rootLogger.detachAppender(fileAppender);
            }
        }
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

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class
    })
    static class MinimalLoggingApp {
    }
}
