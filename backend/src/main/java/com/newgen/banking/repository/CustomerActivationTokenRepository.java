package com.newgen.banking.repository;

import com.newgen.banking.model.CustomerActivationToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface CustomerActivationTokenRepository extends JpaRepository<CustomerActivationToken, Long> {

    Optional<CustomerActivationToken> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM CustomerActivationToken t JOIN FETCH t.user WHERE t.tokenHash = :tokenHash")
    Optional<CustomerActivationToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    List<CustomerActivationToken> findByUserIdAndUsedAtIsNullAndRevokedAtIsNull(Long userId);

    @Modifying
    @Query("UPDATE CustomerActivationToken t SET t.revokedAt = :revokedAt " +
            "WHERE t.user.id = :userId AND t.usedAt IS NULL AND t.revokedAt IS NULL")
    int revokeActiveTokensForUser(@Param("userId") Long userId, @Param("revokedAt") OffsetDateTime revokedAt);
}
