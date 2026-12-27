package com.sovereigngate.payments;

import com.sovereigngate.merchants.MerchantAccess;
import com.sovereigngate.merchants.MerchantContext;
import com.sovereigngate.merchants.Permission;
import com.sovereigngate.payments.PaymentStore.Opened;
import com.sovereigngate.providers.PaymentProvider;
import com.sovereigngate.providers.ProviderPaymentRequest;
import com.sovereigngate.providers.ProviderRegistry;
import com.sovereigngate.providers.ProviderResult;
import com.sovereigngate.providers.ProviderUnavailableException;
import com.sovereigngate.providers.ProviderVerifyRequest;
import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

@ApplicationScoped
public class PaymentService {

    private static final Logger LOG = Logger.getLogger(PaymentService.class);

    @Inject
    MerchantAccess merchantAccess;

    @Inject
    ProviderRegistry providers;

    @Inject
    PaymentStore store;

    /**
     * Saves the payment, calls the provider, then saves the answer. This method has no transaction of its own on
     * purpose: the payment must already be saved before any money can move, and a slow provider must not hold a
     * database connection.
     */
    public PaymentResponse create(String idempotencyKey, CreatePaymentRequest request) {
        MerchantContext caller = merchantAccess.require(Permission.PAYMENTS_CREATE);
        NewPayment details = NewPayment.from(request);
        PaymentProvider provider = providers.get(details.provider());

        Opened opened = store.open(caller, idempotencyKey, details);
        // A repeated request reports the first one's payment and never calls the provider again
        Payment payment = opened.isNew() ? collect(opened.payment(), provider, details) : opened.payment();
        if (payment.getStatus() == PaymentStatus.FAILED) {
            throw new ApiException(ErrorCode.PAYMENT_FAILED, "Provider rejected transaction");
        }
        return PaymentResponse.from(payment);
    }

    public PaymentResponse get(String publicId) {
        MerchantContext caller = merchantAccess.require(Permission.PAYMENTS_READ);
        return PaymentResponse.from(store.getOwned(caller.merchantId(), PaymentId.parse(publicId)));
    }

    /**
     * Asks the provider for the latest status of a pending payment and saves it. A payment with a final status is
     * returned as it is, without calling the provider. Unlike {@link #create}, a failed payment is a normal answer
     * here, because the request itself worked.
     */
    public PaymentResponse verify(String publicId) {
        MerchantContext caller = merchantAccess.require(Permission.PAYMENTS_READ);
        Payment payment = store.getOwned(caller.merchantId(), PaymentId.parse(publicId));
        if (!payment.isPending()) {
            return PaymentResponse.from(payment);
        }
        PaymentProvider provider = providers.get(payment.getProvider());
        ProviderResult result;
        try {
            result = provider.verify(new ProviderVerifyRequest(payment.getId(), payment.getProviderReference()));
        } catch (ProviderUnavailableException noAnswer) {
            LOG.warnf(noAnswer, "No clear answer from %s when verifying payment %s", provider.type(), payment.getId());
            throw new ApiException(
                    ErrorCode.PROVIDER_UNAVAILABLE, "The provider did not answer. The payment is still pending");
        }
        return PaymentResponse.from(store.applyVerification(payment.getMerchantId(), payment.getId(), result, false));
    }

    private Payment collect(Payment payment, PaymentProvider provider, NewPayment details) {
        ProviderResult result;
        try {
            result = provider.initiate(new ProviderPaymentRequest(
                    payment.getId(), details.amount(), details.currency(), details.customerPhone()));
        } catch (ProviderUnavailableException unknownOutcome) {
            // The customer may have been charged, so the payment stays pending until it is verified. Never mark it
            // failed.
            LOG.warnf(unknownOutcome, "No clear answer from %s for payment %s", provider.type(), payment.getId());
            return payment;
        }
        return store.settle(payment.getMerchantId(), payment.getId(), result);
    }
}
