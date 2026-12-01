package com.newgen.banking.repository;

import com.newgen.banking.model.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByAccountNumber(String accountNumber);

    List<Account> findByCustomerId(Long customerId);

    List<Account> findByStatus(String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);

    @Query(
            value = """
                    SELECT a FROM Account a
                    JOIN FETCH a.customer c
                    WHERE (:accountType IS NULL OR :accountType = '' OR a.accountType = :accountType)
                      AND (:status IS NULL OR :status = '' OR a.status = :status)
                      AND (:search IS NULL OR :search = ''
                           OR LOWER(a.accountNumber) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(c.firstName) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(c.lastName) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(c.email) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR CAST(c.id AS string) = :search)
                    """,
            countQuery = """
                    SELECT COUNT(a) FROM Account a
                    JOIN a.customer c
                    WHERE (:accountType IS NULL OR :accountType = '' OR a.accountType = :accountType)
                      AND (:status IS NULL OR :status = '' OR a.status = :status)
                      AND (:search IS NULL OR :search = ''
                           OR LOWER(a.accountNumber) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(c.firstName) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(c.lastName) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR LOWER(c.email) LIKE LOWER(CONCAT('%', :search, '%'))
                           OR CAST(c.id AS string) = :search)
                    """
    )
    Page<Account> searchAccounts(
            @Param("search") String search,
            @Param("accountType") String accountType,
            @Param("status") String status,
            Pageable pageable);
}
