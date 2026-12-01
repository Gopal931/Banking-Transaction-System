package com.newgen.banking.repository;

import com.newgen.banking.model.BankTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface BankTransactionRepository extends JpaRepository<BankTransaction, Long> {

    Optional<BankTransaction> findByTransactionReference(String transactionReference);

    Optional<BankTransaction> findByIdempotencyKey(String idempotencyKey);

    List<BankTransaction> findByStatus(String status);

    List<BankTransaction> findByTransactionType(String transactionType);

    @Query("SELECT t FROM BankTransaction t WHERE t.sourceAccount.id = :accountId OR t.targetAccount.id = :accountId")
    Page<BankTransaction> findByAccountId(@Param("accountId") Long accountId, Pageable pageable);

    @Query("""
            SELECT t FROM BankTransaction t
            WHERE (t.sourceAccount.id = :accountId OR t.targetAccount.id = :accountId)
              AND (:transactionType IS NULL OR t.transactionType = :transactionType)
              AND t.createdAt >= :startDateTime
              AND t.createdAt < :endDateTime
            """)
    Page<BankTransaction> findByAccountIdWithFilters(
            @Param("accountId") Long accountId,
            @Param("transactionType") String transactionType,
            @Param("startDateTime") OffsetDateTime startDateTime,
            @Param("endDateTime") OffsetDateTime endDateTime,
            Pageable pageable);

    @Query(
            value = """
                    SELECT t FROM BankTransaction t
                    LEFT JOIN FETCH t.sourceAccount sa
                    LEFT JOIN FETCH sa.customer sc
                    LEFT JOIN FETCH t.targetAccount ta
                    LEFT JOIN FETCH ta.customer tc
                    WHERE (:transactionType IS NULL OR :transactionType = '' OR t.transactionType = :transactionType)
                      AND (:status IS NULL OR :status = '' OR t.status = :status)
                      AND t.createdAt >= :startDateTime
                      AND t.createdAt < :endDateTime
                      AND (:search IS NULL OR :search = ''
                           OR LOWER(t.transactionReference) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR CAST(t.id AS string) = :search
                           OR (sa IS NOT NULL AND LOWER(sa.accountNumber) LIKE LOWER(CONCAT('%', :search, '%')))
                           OR (ta IS NOT NULL AND LOWER(ta.accountNumber) LIKE LOWER(CONCAT('%', :search, '%')))
                           OR (sc IS NOT NULL AND (
                                LOWER(sc.firstName) LIKE LOWER(CONCAT('%', :search, '%'))
                                OR LOWER(sc.lastName) LIKE LOWER(CONCAT('%', :search, '%'))
                                OR LOWER(sc.email) LIKE LOWER(CONCAT('%', :search, '%'))
                           ))
                           OR (tc IS NOT NULL AND (
                                LOWER(tc.firstName) LIKE LOWER(CONCAT('%', :search, '%'))
                                OR LOWER(tc.lastName) LIKE LOWER(CONCAT('%', :search, '%'))
                                OR LOWER(tc.email) LIKE LOWER(CONCAT('%', :search, '%'))
                           )))
                    """,
            countQuery = """
                    SELECT COUNT(t) FROM BankTransaction t
                    LEFT JOIN t.sourceAccount sa
                    LEFT JOIN sa.customer sc
                    LEFT JOIN t.targetAccount ta
                    LEFT JOIN ta.customer tc
                    WHERE (:transactionType IS NULL OR :transactionType = '' OR t.transactionType = :transactionType)
                      AND (:status IS NULL OR :status = '' OR t.status = :status)
                      AND t.createdAt >= :startDateTime
                      AND t.createdAt < :endDateTime
                      AND (:search IS NULL OR :search = ''
                           OR LOWER(t.transactionReference) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR CAST(t.id AS string) = :search
                           OR (sa IS NOT NULL AND LOWER(sa.accountNumber) LIKE LOWER(CONCAT('%', :search, '%')))
                           OR (ta IS NOT NULL AND LOWER(ta.accountNumber) LIKE LOWER(CONCAT('%', :search, '%')))
                           OR (sc IS NOT NULL AND (
                                LOWER(sc.firstName) LIKE LOWER(CONCAT('%', :search, '%'))
                                OR LOWER(sc.lastName) LIKE LOWER(CONCAT('%', :search, '%'))
                                OR LOWER(sc.email) LIKE LOWER(CONCAT('%', :search, '%'))
                           ))
                           OR (tc IS NOT NULL AND (
                                LOWER(tc.firstName) LIKE LOWER(CONCAT('%', :search, '%'))
                                OR LOWER(tc.lastName) LIKE LOWER(CONCAT('%', :search, '%'))
                                OR LOWER(tc.email) LIKE LOWER(CONCAT('%', :search, '%'))
                           )))
                    """
    )
    Page<BankTransaction> searchTransactions(
            @Param("search") String search,
            @Param("transactionType") String transactionType,
            @Param("status") String status,
            @Param("startDateTime") OffsetDateTime startDateTime,
            @Param("endDateTime") OffsetDateTime endDateTime,
            Pageable pageable);
}
