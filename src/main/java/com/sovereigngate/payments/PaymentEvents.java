package com.sovereigngate.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.util.UUID;

/**
 * Records each step of a payment twice, for two readers: payment_events is the permanent history, and events is the
 * queue that webhook delivery will read. Writing both in the payment's own transaction means none can be lost.
 */
@ApplicationScoped
public class PaymentEvents {

    static final String CREATED = "payment.created";
    static final String PENDING = "payment.pending";
    static final String COMPLETED = "payment.completed";
    static final String FAILED = "payment.failed";

    @Inject
    EntityManager entityManager;

    @Transactional(Transactional.TxType.MANDATORY)
    void publish(Payment payment, String type) {
        // The foreign key needs the payment row first, and native SQL does not reliably trigger that insert
        entityManager.flush();
        entityManager
                .createNativeQuery("INSERT INTO payment_events (id, payment_id, type) VALUES (:id, :paymentId, :type)")
                .setParameter("id", UUID.randomUUID())
                .setParameter("paymentId", payment.getId())
                .setParameter("type", type)
                .executeUpdate();
        entityManager
                .createNativeQuery("""
                        INSERT INTO events (id, merchant_id, aggregate_id, type, payload)
                        VALUES (:id, :merchantId, :paymentId, :type,
                                jsonb_build_object('payment_id', CAST(:publicId AS text)))""")
                .setParameter("id", UUID.randomUUID())
                .setParameter("merchantId", payment.getMerchantId())
                .setParameter("paymentId", payment.getId())
                .setParameter("type", type)
                .setParameter("publicId", PaymentId.format(payment.getId()))
                .executeUpdate();
    }
}
