package com.sovereigngate.providers;

/**
 * What the payment engine needs from a provider. Everything specific to MTN, Airtel or Flutterwave stays behind it.
 *
 * <p>Refund and webhook handling (docs/sovereigngate-provider-contracts.md) join this interface together with the
 * endpoints that use them.
 */
public interface PaymentProvider {

    ProviderType type();

    /**
     * Asks the provider to collect the money. Send the payment id as the provider's own idempotency reference.
     *
     * @throws ProviderUnavailableException when the outcome is unknown, for example after a timeout. A clear refusal by
     *     the provider is a FAILED result, not an exception.
     */
    ProviderResult initiate(ProviderPaymentRequest request);

    /**
     * Asks the provider what became of a payment. Providers look it up by the payment id sent to {@link #initiate}, so
     * this also works when that call timed out and no provider reference was ever received.
     *
     * @throws ProviderUnavailableException when the provider gives no clear answer. "Still waiting for the customer"
     *     is a PENDING result, not an exception.
     */
    ProviderResult verify(ProviderVerifyRequest request);
}
