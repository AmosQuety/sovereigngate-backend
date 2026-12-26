package com.sovereigngate.payments;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;

/** Every lookup needs the merchant id, so one merchant can never reach another's payment by guessing its id. */
@ApplicationScoped
public class PaymentRepository implements PanacheRepositoryBase<Payment, UUID> {

    Optional<Payment> findOwned(UUID merchantId, UUID paymentId) {
        return find("id = ?1 AND merchantId = ?2", paymentId, merchantId).firstResultOptional();
    }

    Payment lockOwned(UUID merchantId, UUID paymentId) {
        return find("id = ?1 AND merchantId = ?2", paymentId, merchantId)
                .withLock(LockModeType.PESSIMISTIC_WRITE)
                .singleResult();
    }
}
