package com.sovereigngate.merchants;

import static com.sovereigngate.merchants.Permission.PAYMENTS_CREATE;
import static com.sovereigngate.merchants.Permission.PAYMENTS_READ;

import java.util.Set;

/** The permissions each role grants. Code checks permissions, never roles, so this file is the only place to change. */
public enum MerchantRole {
    OWNER(Set.of(PAYMENTS_CREATE, PAYMENTS_READ)),
    ADMIN(Set.of(PAYMENTS_CREATE, PAYMENTS_READ)),
    FINANCE(Set.of(PAYMENTS_READ)),
    // The RBAC document gives developers API keys, logs and webhooks, but no access to payments
    DEVELOPER(Set.of()),
    VIEWER(Set.of(PAYMENTS_READ));

    private final Set<Permission> permissions;

    MerchantRole(Set<Permission> permissions) {
        this.permissions = permissions;
    }

    boolean allows(Permission permission) {
        return permissions.contains(permission);
    }
}
