package com.sovereigngate.providers;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;

/** The provider accounts a merchant has connected. Connecting one, with encrypted credentials, is not built yet. */
@ApplicationScoped
public class ProviderConnections {

    @Inject
    EntityManager entityManager;

    public Optional<UUID> findConnected(UUID merchantId, ProviderType provider) {
        return entityManager
                .createNativeQuery("""
                        SELECT id FROM provider_connections
                        WHERE merchant_id = :merchantId AND provider = :provider AND status = 'CONNECTED'""", UUID.class)
                .setParameter("merchantId", merchantId)
                .setParameter("provider", provider.name())
                .getResultStream()
                .map(UUID.class::cast)
                .findFirst();
    }
}
