package com.newgen.banking.security;

import com.newgen.banking.model.AppUser;
import com.newgen.banking.model.Customer;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String TEST_SECRET = Base64.getEncoder().encodeToString(
            "unit-test-only-jwt-secret-key-256-bits-long!!".getBytes(StandardCharsets.UTF_8));

    private JwtService createJwtService(long expirationMs) {
        JwtProperties props = new JwtProperties();
        props.setSecret(TEST_SECRET);
        props.setExpirationMs(expirationMs);
        return new JwtService(props);
    }

    @Test
    @DisplayName("1. Generates valid HS256 JWT with stable app_user.id subject and expected claims")
    void testGenerateAndValidateCustomerAndAdminTokens() {
        JwtService jwtService = createJwtService(3_600_000L);

        Customer customer = new Customer("Alex", "Morgan", "alex@example.com", "+1-555-0101", "ACTIVE");
        customer.setId(99L);
        AppUser customerUser = new AppUser("alex@example.com", "CUSTOMER", customer, "ACTIVE");
        customerUser.setId(42L);
        customerUser.setTokenVersion(3L);

        String customerToken = jwtService.generateAccessToken(customerUser);
        Claims customerClaims = jwtService.parseAndValidate(customerToken);

        assertThat(customerClaims.getSubject()).isEqualTo("42");
        assertThat(customerClaims.getSubject()).doesNotContain("alex@example.com");
        assertThat(jwtService.extractUserId(customerClaims)).isEqualTo(42L);
        assertThat(jwtService.extractCustomerId(customerClaims)).isEqualTo(99L);
        assertThat(jwtService.extractRole(customerClaims)).isEqualTo("CUSTOMER");
        assertThat(jwtService.extractTokenVersion(customerClaims)).isEqualTo(3L);
        assertThat(jwtService.extractJti(customerClaims)).isNotBlank();
        assertThat(customerClaims.getIssuedAt()).isNotNull();
        assertThat(customerClaims.getExpiration()).isAfter(customerClaims.getIssuedAt());
        assertThat(jwtService.getExpirationSeconds()).isEqualTo(3600L);

        AppUser adminUser = new AppUser("admin@newgenbank.local", "ADMIN", null, "ACTIVE");
        adminUser.setId(7L);
        adminUser.setTokenVersion(1L);
        Claims adminClaims = jwtService.parseAndValidate(jwtService.generateAccessToken(adminUser));
        assertThat(adminClaims.getSubject()).isEqualTo("7");
        assertThat(jwtService.extractCustomerId(adminClaims)).isNull();
        assertThat(jwtService.extractRole(adminClaims)).isEqualTo("ADMIN");
    }

    @Test
    @DisplayName("2. Rejects expired JWT tokens")
    void testRejectsExpiredToken() throws Exception {
        JwtService jwtService = createJwtService(10L);
        AppUser user = new AppUser("user@example.com", "ADMIN", null, "ACTIVE");
        user.setId(1L);

        String token = jwtService.generateAccessToken(user);
        Thread.sleep(30L);

        assertThatThrownBy(() -> jwtService.parseAndValidate(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    @DisplayName("3. Rejects JWT signed with a different secret key")
    void testRejectsInvalidSignature() {
        JwtService jwtService = createJwtService(3_600_000L);
        SecretKey otherKey = Keys.hmacShaKeyFor(
                "different-unit-test-secret-key-at-least-32-bytes".getBytes(StandardCharsets.UTF_8));

        String forgedToken = Jwts.builder()
                .subject("1")
                .claim("role", "ADMIN")
                .signWith(otherKey, Jwts.SIG.HS256)
                .compact();

        assertThatThrownBy(() -> jwtService.parseAndValidate(forgedToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("4. Rejects malformed JWT tokens")
    void testRejectsMalformedToken() {
        JwtService jwtService = createJwtService(3_600_000L);

        assertThatThrownBy(() -> jwtService.parseAndValidate("not.a.valid.jwt"))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwtService.parseAndValidate(""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("5. Validates JwtProperties secret strength and expiration")
    void testJwtPropertiesValidation() {
        JwtProperties missingSecret = new JwtProperties();
        assertThatThrownBy(missingSecret::validate).isInstanceOf(IllegalStateException.class);

        JwtProperties shortSecret = new JwtProperties();
        shortSecret.setSecret(Base64.getEncoder().encodeToString("too-short".getBytes(StandardCharsets.UTF_8)));
        assertThatThrownBy(shortSecret::validate).isInstanceOf(IllegalStateException.class);

        JwtProperties badExpiration = new JwtProperties();
        badExpiration.setSecret(TEST_SECRET);
        badExpiration.setExpirationMs(0L);
        assertThatThrownBy(badExpiration::validate).isInstanceOf(IllegalStateException.class);
    }
}
