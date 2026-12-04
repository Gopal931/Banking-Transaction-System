package com.newgen.banking.repository;

import com.newgen.banking.model.FailedTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FailedTransactionRepository extends JpaRepository<FailedTransaction, Long> {

    List<FailedTransaction> findByErrorCode(String errorCode);

    List<FailedTransaction> findByTransactionReference(String transactionReference);

    @Query(
            value = """
                    SELECT f FROM FailedTransaction f
                    LEFT JOIN FETCH f.sourceAccount sa
                    LEFT JOIN FETCH f.targetAccount ta
                    WHERE (:transactionType IS NULL OR :transactionType = '' OR f.transactionType = :transactionType)
                      AND (:errorCode IS NULL OR :errorCode = '' OR f.errorCode = :errorCode)
                      AND (:search IS NULL OR :search = ''
                           OR LOWER(f.transactionReference) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(f.errorCode) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(f.errorMessage) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR (sa IS NOT NULL AND LOWER(sa.accountNumber) LIKE LOWER(CONCAT('%', :search, '%')))
                           OR (ta IS NOT NULL AND LOWER(ta.accountNumber) LIKE LOWER(CONCAT('%', :search, '%'))))
                    """,
            countQuery = """
                    SELECT COUNT(f) FROM FailedTransaction f
                    LEFT JOIN f.sourceAccount sa
                    LEFT JOIN f.targetAccount ta
                    WHERE (:transactionType IS NULL OR :transactionType = '' OR f.transactionType = :transactionType)
                      AND (:errorCode IS NULL OR :errorCode = '' OR f.errorCode = :errorCode)
                      AND (:search IS NULL OR :search = ''
                           OR LOWER(f.transactionReference) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(f.errorCode) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(f.errorMessage) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR (sa IS NOT NULL AND LOWER(sa.accountNumber) LIKE LOWER(CONCAT('%', :search, '%')))
                           OR (ta IS NOT NULL AND LOWER(ta.accountNumber) LIKE LOWER(CONCAT('%', :search, '%'))))
                    """
    )
    Page<FailedTransaction> searchFailedTransactions(
            @Param("search") String search,
            @Param("transactionType") String transactionType,
            @Param("errorCode") String errorCode,
            Pageable pageable);

    @Query(
            value = """
                    SELECT f FROM FailedTransaction f
                    LEFT JOIN FETCH f.sourceAccount sa
                    LEFT JOIN FETCH f.targetAccount ta
                    WHERE ((sa IS NOT NULL AND sa.customer.id = :customerId)
                           OR (ta IS NOT NULL AND ta.customer.id = :customerId))
                      AND (:transactionType IS NULL OR :transactionType = '' OR f.transactionType = :transactionType)
                    """,
            countQuery = """
                    SELECT COUNT(f) FROM FailedTransaction f
                    LEFT JOIN f.sourceAccount sa
                    LEFT JOIN f.targetAccount ta
                    WHERE ((sa IS NOT NULL AND sa.customer.id = :customerId)
                           OR (ta IS NOT NULL AND ta.customer.id = :customerId))
                      AND (:transactionType IS NULL OR :transactionType = '' OR f.transactionType = :transactionType)
                    """
    )
    Page<FailedTransaction> findByCustomerId(
            @Param("customerId") Long customerId,
            @Param("transactionType") String transactionType,
            Pageable pageable);
}
