package com.newgen.banking.repository;

import com.newgen.banking.model.RevokedJwt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;

@Repository
public interface RevokedJwtRepository extends JpaRepository<RevokedJwt, String> {

    boolean existsByJti(String jti);

    @Modifying
    int deleteByExpiresAtBefore(OffsetDateTime cutoff);
}
