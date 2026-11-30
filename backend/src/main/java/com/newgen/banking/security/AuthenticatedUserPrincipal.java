package com.newgen.banking.security;

import java.security.Principal;
import java.util.Objects;

/**
 * Immutable authenticated principal backed by the stable {@code app_user.id} identity.
 */
public final class AuthenticatedUserPrincipal implements Principal {

    private final Long userId;
    private final Long customerId;
    private final String role;

    public AuthenticatedUserPrincipal(Long userId, Long customerId, String role) {
        this.userId = Objects.requireNonNull(userId, "userId must not be null");
        this.customerId = customerId;
        this.role = Objects.requireNonNull(role, "role must not be null");
    }

    public Long getUserId() {
        return userId;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public String getRole() {
        return role;
    }

    @Override
    public String getName() {
        return String.valueOf(userId);
    }
}
