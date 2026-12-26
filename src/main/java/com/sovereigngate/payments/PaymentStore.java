package com.sovereigngate.payments;

import com.sovereigngate.audit.AuditLog;
import com.sovereigngate.merchants.MerchantContext;
import com.sovereigngate.providers.ProviderConnections;
import com.sovereigngate.providers.ProviderResult;
import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import com.sovereigngate.shared.idempotency.IdempotencyKeys;
import com.sovereigngate.transactions.Ledger;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.UUID;

/** The database half of taking a payment. Each method is one transaction: all of its writes are saved, or none. */
@ApplicationScoped
public class PaymentStore {

    /** A payment, and whether this request created it or an earlier one with the same key did. */
    record Opened(Payment payment, boolean isNew) {}

    @Inject
    PaymentRepository payments;

    @Inject
    ProviderConnections connections;

    @Inject
    IdempotencyKeys idempotencyKeys;

    @Inject
    PaymentEvents events;

    @Inject
    Ledger ledger;

    @Inject
    AuditLog auditLog;

    @Transactional
    Opened open(MerchantContext caller, String idempotencyKey, NewPayment details) {
        UUID newId = UUID.randomUUID();
        UUID claimedId = idempotencyKeys.claim(caller.merchantId(), idempotencyKey, details.fingerprint(), newId);
        if (!claimedId.equals(newId)) {
            return new Opened(getOwned(caller.merchantId(), claimedId), false);
        }
        UUID connectionId = connections
                .findConnected(caller.merchantId(), details.provider())
                .orElseThrow(() ->
                        new ApiException(ErrorCode.PROVIDER_NOT_CONNECTED, "This payment provider is not connected"));
        Payment payment = new Payment(newId, caller.merchantId(), connectionId, details);
        payments.persist(payment);
        events.publish(payment, PaymentEvents.CREATED);
        auditLog.record(caller, PaymentEvents.CREATED, PaymentId.format(newId));
        return new Opened(payment, true);
    }

    /** Saves the provider's answer. A payment that something else already settled is returned as it is. */
    @Transactional
    Payment settle(UUID merchantId, UUID paymentId, ProviderResult result) {
        Payment payment = payments.lockOwned(merchantId, paymentId);
        if (!payment.isPending()) {
            return payment;
        }
        payment.recordProviderResult(result);
        switch (result.outcome()) {
            case PENDING -> events.publish(payment, PaymentEvents.PENDING);
            case FAILED -> events.publish(payment, PaymentEvents.FAILED);
            case SUCCESS -> {
                events.publish(payment, PaymentEvents.COMPLETED);
                ledger.recordPayment(merchantId, paymentId, payment.getAmount(), payment.getCurrency());
            }
        }
        return payment;
    }

    @Transactional
    Payment getOwned(UUID merchantId, UUID paymentId) {
        return payments.findOwned(merchantId, paymentId).orElseThrow(PaymentId::notFound);
    }
}
