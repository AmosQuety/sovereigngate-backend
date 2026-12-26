package com.sovereigngate.audit;

import com.sovereigngate.merchants.MerchantContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.util.UUID;

/** Records who did what. Entries are only ever added; the database refuses changes to them. */
@ApplicationScoped
public class AuditLog {

    @Inject
    EntityManager entityManager;

    /** Shares the transaction of the action, so an action cannot be saved without its audit entry. */
    @Transactional(Transactional.TxType.MANDATORY)
    public void record(MerchantContext caller, String action, String resource) {
        entityManager
                .createNativeQuery("""
                        INSERT INTO audit_logs (id, merchant_id, actor_id, action, resource)
                        VALUES (:id, :merchantId, :actorId, :action, :resource)""")
                .setParameter("id", UUID.randomUUID())
                .setParameter("merchantId", caller.merchantId())
                .setParameter("actorId", caller.actorId())
                .setParameter("action", action)
                .setParameter("resource", resource)
                .executeUpdate();
    }
}
