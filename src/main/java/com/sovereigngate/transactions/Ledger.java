package com.sovereigngate.transactions;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.math.BigDecimal;
import java.util.UUID;

/** The permanent record of money movements. Entries are only ever added; the database refuses changes to them. */
@ApplicationScoped
public class Ledger {

    @Inject
    EntityManager entityManager;

    /** Must share the transaction that marks the payment successful, so neither can exist without the other. */
    @Transactional(Transactional.TxType.MANDATORY)
    public void recordPayment(UUID merchantId, UUID paymentId, BigDecimal amount, String currency) {
        entityManager
                .createNativeQuery("""
                        INSERT INTO ledger_entries (id, merchant_id, payment_id, type, amount, currency)
                        VALUES (:id, :merchantId, :paymentId, 'PAYMENT', :amount, :currency)""")
                .setParameter("id", UUID.randomUUID())
                .setParameter("merchantId", merchantId)
                .setParameter("paymentId", paymentId)
                .setParameter("amount", amount)
                .setParameter("currency", currency)
                .executeUpdate();
    }
}
