package com.sovereigngate.shared.idempotency;

import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.util.UUID;

/** Makes a retried request return the first result instead of charging again. */
@ApplicationScoped
public class IdempotencyKeys {

    @Inject
    EntityManager entityManager;

    /**
     * Reserves the key for a new resource, or returns the id of the resource it already created. It must share the
     * transaction that creates the resource: a second request with the same key then waits in the database until the
     * first one commits or rolls back.
     */
    @Transactional(Transactional.TxType.MANDATORY)
    public UUID claim(UUID merchantId, String key, String requestHash, UUID newResourceId) {
        int inserted = entityManager
                .createNativeQuery("""
                        INSERT INTO idempotency_keys (merchant_id, key, request_hash, resource_id)
                        VALUES (:merchantId, :key, :requestHash, :resourceId)
                        ON CONFLICT (merchant_id, key) DO NOTHING""")
                .setParameter("merchantId", merchantId)
                .setParameter("key", key)
                .setParameter("requestHash", requestHash)
                .setParameter("resourceId", newResourceId)
                .executeUpdate();
        return inserted == 1 ? newResourceId : existingResource(merchantId, key, requestHash);
    }

    private UUID existingResource(UUID merchantId, String key, String requestHash) {
        Object[] row = (Object[]) entityManager
                .createNativeQuery("""
                        SELECT request_hash, resource_id FROM idempotency_keys
                        WHERE merchant_id = :merchantId AND key = :key""")
                .setParameter("merchantId", merchantId)
                .setParameter("key", key)
                .getSingleResult();
        if (!requestHash.equals(row[0])) {
            throw new ApiException(
                    ErrorCode.IDEMPOTENCY_KEY_REUSED, "This Idempotency-Key was used for a different request");
        }
        return (UUID) row[1];
    }
}
