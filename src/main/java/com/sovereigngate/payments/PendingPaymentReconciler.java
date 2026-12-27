package com.sovereigngate.payments;

import com.sovereigngate.providers.ProviderRegistry;
import com.sovereigngate.providers.ProviderResult;
import com.sovereigngate.providers.ProviderUnavailableException;
import com.sovereigngate.providers.ProviderVerifyRequest;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

/**
 * Settles payments that stay pending because the customer took a while, or because the provider never answered the
 * first call. Each provider call happens outside any transaction, for the same reasons as in {@link PaymentService}.
 */
@ApplicationScoped
public class PendingPaymentReconciler {

    private static final Logger LOG = Logger.getLogger(PendingPaymentReconciler.class);

    @Inject
    PaymentStore store;

    @Inject
    ProviderRegistry providers;

    @Inject
    VerificationSettings settings;

    @Scheduled(
            identity = "pending-payment-reconciliation",
            every = "${sovereigngate.verification.every:30s}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void run() {
        int checked = checkDuePayments();
        if (checked > 0) {
            LOG.infof("Checked %d pending payments", checked);
        }
    }

    /** Checks one batch of due payments and returns how many it checked. */
    int checkDuePayments() {
        var due = store.takeDue(settings.batchSize());
        for (DuePayment payment : due) {
            check(payment);
        }
        return due.size();
    }

    /** One payment's failure is logged and retried later, so it never stops the rest of the batch. */
    private void check(DuePayment payment) {
        ProviderResult result;
        try {
            result = providers
                    .get(payment.provider())
                    .verify(new ProviderVerifyRequest(payment.id(), payment.providerReference()));
        } catch (ProviderUnavailableException noAnswer) {
            LOG.debugf("No clear answer from %s for payment %s", payment.provider(), payment.id());
            store.recordUnansweredCheck(payment.merchantId(), payment.id());
            return;
        } catch (RuntimeException unexpected) {
            LOG.errorf(unexpected, "Could not check payment %s", payment.id());
            store.recordUnansweredCheck(payment.merchantId(), payment.id());
            return;
        }
        store.applyVerification(payment.merchantId(), payment.id(), result, true);
    }
}
