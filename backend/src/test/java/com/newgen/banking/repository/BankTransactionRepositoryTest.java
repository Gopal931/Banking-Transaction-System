package com.newgen.banking.repository;

import com.newgen.banking.model.Account;
import com.newgen.banking.model.BankTransaction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests for BankTransactionRepository using the existing PostgreSQL database.
 * Annotated with @Transactional so test-created records are rolled back safely.
 * Requires DB_PASSWORD environment variable to connect to PostgreSQL.
 */
@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
class BankTransactionRepositoryTest {

    @Autowired
    private BankTransactionRepository bankTransactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    @DisplayName("1. Save and retrieve a bank transaction")
    void testSaveAndRetrieveBankTransaction() {
        Account targetAccount = accountRepository.findById(1L)
                .orElseThrow(() -> new IllegalStateException("Seed account id=1 must exist"));

        String uniqueRef = "TXN-TST-" + System.currentTimeMillis();
        BankTransaction tx = new BankTransaction();
        tx.setTransactionReference(uniqueRef);
        tx.setSourceAccount(null);
        tx.setTargetAccount(targetAccount);
        tx.setTransactionType("DEPOSIT");
        tx.setAmount(new BigDecimal("250.00"));
        tx.setCurrency("USD");
        tx.setStatus("SUCCESS");
        tx.setDescription("JUnit test deposit");
        tx.setCreatedAt(OffsetDateTime.now());

        BankTransaction saved = bankTransactionRepository.save(tx);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getId()).isGreaterThan(0L);

        Optional<BankTransaction> retrieved = bankTransactionRepository.findById(saved.getId());
        assertThat(retrieved).isPresent();
        assertThat(retrieved.get().getTransactionReference()).isEqualTo(uniqueRef);
        assertThat(retrieved.get().getAmount()).isEqualByComparingTo("250.00");
    }

    @Test
    @DisplayName("2. Find transaction by transaction reference")
    void testFindByTransactionReference() {
        Optional<BankTransaction> found = bankTransactionRepository.findByTransactionReference("TXN-20261120-001");

        assertThat(found).isPresent();
        assertThat(found.get().getTransactionType()).isEqualTo("DEPOSIT");
        assertThat(found.get().getStatus()).isEqualTo("SUCCESS");

        Optional<BankTransaction> notFound = bankTransactionRepository.findByTransactionReference("TXN-DOES-NOT-EXIST");
        assertThat(notFound).isEmpty();
    }

    @Test
    @DisplayName("3. Find transactions by status and transaction type")
    void testFindByStatusAndType() {
        List<BankTransaction> successful = bankTransactionRepository.findByStatus("SUCCESS");
        assertThat(successful).isNotEmpty();
        assertThat(successful.size()).isGreaterThanOrEqualTo(4);
        assertThat(successful).allMatch(t -> "SUCCESS".equals(t.getStatus()));

        List<BankTransaction> transfers = bankTransactionRepository.findByTransactionType("TRANSFER");
        assertThat(transfers).isNotEmpty();
        assertThat(transfers).allMatch(t -> "TRANSFER".equals(t.getTransactionType()));
    }

    @Test
    @DisplayName("4. Save and retrieve by idempotencyKey, verify missing key and multiple NULL keys")
    void testFindByIdempotencyKeyAndNullCompatibility() {
        Account targetAccount = accountRepository.findById(1L)
                .orElseThrow(() -> new IllegalStateException("Seed account id=1 must exist"));

        String key = "idem-" + UUID.randomUUID();
        BankTransaction withKey = new BankTransaction();
        withKey.setTransactionReference("TXN-IDEM-" + UUID.randomUUID());
        withKey.setTargetAccount(targetAccount);
        withKey.setTransactionType("DEPOSIT");
        withKey.setAmount(new BigDecimal("100.00"));
        withKey.setCurrency("USD");
        withKey.setStatus("SUCCESS");
        withKey.setDescription("Idempotency key lookup test");
        withKey.setCreatedAt(OffsetDateTime.now());
        withKey.setIdempotencyKey(key);
        bankTransactionRepository.saveAndFlush(withKey);

        Optional<BankTransaction> found = bankTransactionRepository.findByIdempotencyKey(key);
        assertThat(found).isPresent();
        assertThat(found.get().getIdempotencyKey()).isEqualTo(key);

        assertThat(bankTransactionRepository.findByIdempotencyKey("missing-key-" + UUID.randomUUID())).isEmpty();

        BankTransaction nullKey1 = new BankTransaction(
                "TXN-NULL1-" + UUID.randomUUID(), null, targetAccount, "DEPOSIT",
                new BigDecimal("10.00"), "USD", "SUCCESS", "Null key 1");
        BankTransaction nullKey2 = new BankTransaction(
                "TXN-NULL2-" + UUID.randomUUID(), null, targetAccount, "DEPOSIT",
                new BigDecimal("20.00"), "USD", "SUCCESS", "Null key 2");
        bankTransactionRepository.saveAndFlush(nullKey1);
        bankTransactionRepository.saveAndFlush(nullKey2);

        assertThat(nullKey1.getId()).isNotNull();
        assertThat(nullKey2.getId()).isNotNull();
    }

    @Test
    @DisplayName("5. Duplicate non-null idempotencyKey violates uq_transaction_idempotency_key")
    void testDuplicateIdempotencyKeyThrowsDataIntegrityViolation() {
        Account targetAccount = accountRepository.findById(1L)
                .orElseThrow(() -> new IllegalStateException("Seed account id=1 must exist"));

        String duplicateKey = "idem-dup-" + UUID.randomUUID();

        BankTransaction first = new BankTransaction(
                "TXN-DUP1-" + UUID.randomUUID(), null, targetAccount, "DEPOSIT",
                new BigDecimal("50.00"), "USD", "SUCCESS", "First");
        first.setIdempotencyKey(duplicateKey);
        bankTransactionRepository.saveAndFlush(first);

        BankTransaction second = new BankTransaction(
                "TXN-DUP2-" + UUID.randomUUID(), null, targetAccount, "DEPOSIT",
                new BigDecimal("50.00"), "USD", "SUCCESS", "Second");
        second.setIdempotencyKey(duplicateKey);

        assertThatThrownBy(() -> bankTransactionRepository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
