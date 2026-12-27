package com.sovereigngate.payments;

import com.sovereigngate.audit.AuditLog;
import com.sovereigngate.merchants.MerchantContext;
import com.sovereigngate.providers.ProviderConnections;
import com.sovereigngate.providers.ProviderResult;
import com.sovereigngate.providers.ProviderType;
import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import com.sovereigngate.shared.idempotency.IdempotencyKeys;
import com.sovereigngate.transactions.Ledger;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jboss.logging.Logger;

/** The database half of taking a payment. Each method is one transaction: all of its writes are saved, or none. */
@ApplicationScoped
public class PaymentStore {

    private static final Logger LOG = Logger.getLogger(PaymentStore.class);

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

    @Inject
    VerificationSettings verification;

    @Inject
    EntityManager entityManager;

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
        Instant firstCheck = Instant.now().plus(verification.firstCheckAfter());
        Payment payment = new Payment(newId, caller.merchantId(), connectionId, details, firstCheck);
        payments.persist(payment);
        events.publish(payment, PaymentEvents.CREATED);
        auditLog.record(caller, PaymentEvents.CREATED, PaymentId.format(newId));
        return new Opened(payment, true);
    }

    /** Saves the provider's first answer. A payment that something else already settled is returned as it is. */
    @Transactional
    Payment settle(UUID merchantId, UUID paymentId, ProviderResult result) {
        Payment payment = payments.lockOwned(merchantId, paymentId);
        if (!payment.isPending()) {
            return payment;
        }
        apply(payment, result);
        if (result.outcome() == ProviderResult.Outcome.PENDING) {
            events.publish(payment, PaymentEvents.PENDING);
        }
        return payment;
    }

    /**
     * Saves the answer to a verification. A payment that is still pending gets no new event, because it already has
     * one. When {@code countsAsCheck} is true, the job's schedule moves on; a merchant's own request leaves it alone.
     */
    @Transactional
    Payment applyVerification(UUID merchantId, UUID paymentId, ProviderResult result, boolean countsAsCheck) {
        Payment payment = payments.lockOwned(merchantId, paymentId);
        if (!payment.isPending()) {
            return payment;
        }
        apply(payment, result);
        if (payment.isPending() && countsAsCheck) {
            scheduleNextCheck(payment);
        }
        return payment;
    }

    /** Counts a check that got no clear answer from the provider. */
    @Transactional
    void recordUnansweredCheck(UUID merchantId, UUID paymentId) {
        Payment payment = payments.lockOwned(merchantId, paymentId);
        if (payment.isPending()) {
            scheduleNextCheck(payment);
        }
    }

    /**
     * Takes up to {@code limit} pending payments that are due for a check, and hides them from other runs for the
     * lease time. SKIP LOCKED lets several servers run the job at once without taking the same payment.
     */
    @Transactional
    List<DuePayment> takeDue(int limit) {
        Instant now = Instant.now();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery("""
                        SELECT id, merchant_id, provider, provider_reference FROM payments
                        WHERE status = 'PENDING' AND next_verify_at <= :now
                        ORDER BY next_verify_at
                        LIMIT :limit
                        FOR UPDATE SKIP LOCKED""")
                .setParameter("now", now)
                .setParameter("limit", limit)
                .getResultList();
        List<DuePayment> due = rows.stream()
                .map(row -> new DuePayment(
                        (UUID) row[0], (UUID) row[1], ProviderType.valueOf((String) row[2]), (String) row[3]))
                .toList();
        if (!due.isEmpty()) {
            entityManager
                    .createNativeQuery("UPDATE payments SET next_verify_at = :leaseEnd WHERE id IN (:ids)")
                    .setParameter("leaseEnd", now.plus(verification.lease()))
                    .setParameter("ids", due.stream().map(DuePayment::id).toList())
                    .executeUpdate();
        }
        return due;
    }

    @Transactional
    Payment getOwned(UUID merchantId, UUID paymentId) {
        return payments.findOwned(merchantId, paymentId).orElseThrow(PaymentId::notFound);
    }

    /** Records the answer, with its event and, on success, its ledger entry, all in the caller's transaction. */
    private void apply(Payment payment, ProviderResult result) {
        payment.recordProviderResult(result);
        switch (result.outcome()) {
            case PENDING -> {}
            case FAILED -> events.publish(payment, PaymentEvents.FAILED);
            case SUCCESS -> {
                events.publish(payment, PaymentEvents.COMPLETED);
                ledger.recordPayment(
                        payment.getMerchantId(), payment.getId(), payment.getAmount(), payment.getCurrency());
            }
        }
    }

    private void scheduleNextCheck(Payment payment) {
        Instant next = verification.nextCheckAfter(payment.getVerifyAttempts() + 1, Instant.now());
        payment.recordCheck(next);
        if (next == null) {
            LOG.warnf(
                    "Payment %s is still pending after %d checks. The job has stopped checking it; verify it by hand",
                    payment.getId(), payment.getVerifyAttempts());
        }
    }
}
