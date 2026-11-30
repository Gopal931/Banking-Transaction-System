package com.newgen.banking.security;

import com.newgen.banking.model.AppUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;

/**
 * Generates and validates HS256 JWT access tokens using the stable {@code app_user.id} as subject.
 */
@Service
public class JwtService {

    static final String CLAIM_UID = "uid";
    static final String CLAIM_CID = "cid";
    static final String CLAIM_ROLE = "role";
    static final String CLAIM_VER = "ver";

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(JwtProperties jwtProperties) {
        Objects.requireNonNull(jwtProperties, "jwtProperties must not be null");
        jwtProperties.validate();
        byte[] keyBytes = Base64.getDecoder().decode(jwtProperties.getSecret().trim());
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.expirationMs = jwtProperties.getExpirationMs();
    }

    public String generateAccessToken(AppUser user) {
        Objects.requireNonNull(user, "user must not be null");
        Objects.requireNonNull(user.getId(), "user.id must not be null");
        Objects.requireNonNull(user.getRole(), "user.role must not be null");

        Instant now = Instant.now();
        Instant expiresAt = now.plusMillis(expirationMs);
        String jti = UUID.randomUUID().toString();

        var builder = Jwts.builder()
                .id(jti)
                .subject(String.valueOf(user.getId()))
                .claim(CLAIM_UID, user.getId())
                .claim(CLAIM_ROLE, user.getRole())
                .claim(CLAIM_VER, user.getTokenVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt));

        if (user.getCustomer() != null && user.getCustomer().getId() != null) {
            builder.claim(CLAIM_CID, user.getCustomer().getId());
        }

        return builder.signWith(signingKey, Jwts.SIG.HS256).compact();
    }

    public Claims parseAndValidate(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public Long extractUserId(Claims claims) {
        String subject = claims.getSubject();
        if (subject != null && !subject.isBlank()) {
            return Long.parseLong(subject);
        }
        Number uid = claims.get(CLAIM_UID, Number.class);
        if (uid == null) {
            throw new IllegalArgumentException("Missing user identity in JWT claims");
        }
        return uid.longValue();
    }

    public Long extractCustomerId(Claims claims) {
        Number cid = claims.get(CLAIM_CID, Number.class);
        return cid != null ? cid.longValue() : null;
    }

    public String extractRole(Claims claims) {
        String role = claims.get(CLAIM_ROLE, String.class);
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("Missing role in JWT claims");
        }
        return role;
    }

    public String extractJti(Claims claims) {
        String jti = claims.getId();
        if (jti == null || jti.isBlank()) {
            throw new IllegalArgumentException("Missing jti in JWT claims");
        }
        return jti;
    }

    public long extractTokenVersion(Claims claims) {
        Number ver = claims.get(CLAIM_VER, Number.class);
        if (ver == null) {
            throw new IllegalArgumentException("Missing token version in JWT claims");
        }
        return ver.longValue();
    }

    public long getExpirationSeconds() {
        return expirationMs / 1000L;
    }
}
