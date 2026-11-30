package com.newgen.banking.model;

import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class AuthEntitiesTest {

    @Test
    @DisplayName("1. AppUser normalizes email, links Customer for CUSTOMER role, and allows null Customer for ADMIN")
    void testAppUserNormalizationAndRoleSeparation() {
        Customer customer = new Customer("Alex", "Morgan", "alex.morgan@example.com", "+1-555-0101", "ACTIVE");
        customer.setId(42L);

        AppUser customerUser = new AppUser("  Alex.Morgan@Example.COM  ", "CUSTOMER", customer, null);
        assertThat(customerUser.getEmail()).isEqualTo("alex.morgan@example.com");
        assertThat(customerUser.getRole()).isEqualTo("CUSTOMER");
        assertThat(customerUser.getCustomer()).isSameAs(customer);
        assertThat(customerUser.getStatus()).isEqualTo("PENDING_ACTIVATION");
        assertThat(customerUser.getFailedLoginAttempts()).isZero();
        assertThat(customerUser.getTokenVersion()).isZero();
        assertThat(customerUser.getPasswordHash()).isNull();

        AppUser adminUser = new AppUser("Admin@NewGenBank.Local", "ADMIN", null, "ACTIVE");
        assertThat(adminUser.getEmail()).isEqualTo("admin@newgenbank.local");
        assertThat(adminUser.getRole()).isEqualTo("ADMIN");
        assertThat(adminUser.getCustomer()).isNull();
        assertThat(adminUser.getStatus()).isEqualTo("ACTIVE");

        adminUser.setEmail("  UPDATED.ADMIN@NewGenBank.Local ");
        assertThat(adminUser.getEmail()).isEqualTo("updated.admin@newgenbank.local");
    }

    @Test
    @DisplayName("2. CustomerActivationToken enforces 24-hour expiry, single-use, and revocation")
    void testActivationTokenLifecycleAndSha256Hash() throws Exception {
        AppUser user = new AppUser("cust@example.com", "CUSTOMER", new Customer(), "PENDING_ACTIVATION");
        OffsetDateTime now = OffsetDateTime.now();

        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest("sample-raw-token-for-unit-test".getBytes(StandardCharsets.UTF_8));
        String tokenHash = HexFormat.of().formatHex(digest);

        CustomerActivationToken token = new CustomerActivationToken(user, tokenHash, now.plusHours(24));
        assertThat(token.getTokenHash()).hasSize(64);
        assertThat(token.isUsable(now)).isTrue();
        assertThat(token.isUsable(now.plusHours(25))).isFalse();

        // Single-use check
        token.setUsedAt(now.plusMinutes(5));
        assertThat(token.isUsable(now.plusMinutes(6))).isFalse();

        // Revocation check
        CustomerActivationToken revocable = new CustomerActivationToken(user, tokenHash, now.plusHours(24));
        revocable.setRevokedAt(now.plusMinutes(1));
        assertThat(revocable.isUsable(now.plusMinutes(2))).isFalse();
    }

    @Test
    @DisplayName("3. RevokedJwt stores jti, expiresAt, and revokedAt")
    void testRevokedJwtEntity() {
        OffsetDateTime expiresAt = OffsetDateTime.now().plusHours(1);
        RevokedJwt revoked = new RevokedJwt("jti-12345", expiresAt);

        assertThat(revoked.getJti()).isEqualTo("jti-12345");
        assertThat(revoked.getExpiresAt()).isEqualTo(expiresAt);
        assertThat(revoked.getRevokedAt()).isNotNull();
    }

    @Test
    @DisplayName("4. Auth JPA entities map to expected phase-8-auth-schema.sql table and join names")
    void testJpaTableAndJoinMappings() throws Exception {
        assertThat(AppUser.class.getAnnotation(Table.class).name()).isEqualTo("app_user");
        assertThat(CustomerActivationToken.class.getAnnotation(Table.class).name())
                .isEqualTo("customer_activation_token");
        assertThat(RevokedJwt.class.getAnnotation(Table.class).name()).isEqualTo("revoked_jwt");

        var customerField = AppUser.class.getDeclaredField("customer");
        assertThat(customerField.getAnnotation(OneToOne.class)).isNotNull();
        assertThat(customerField.getAnnotation(JoinColumn.class).name()).isEqualTo("customer_id");
        assertThat(customerField.getAnnotation(JoinColumn.class).unique()).isTrue();
    }
}
