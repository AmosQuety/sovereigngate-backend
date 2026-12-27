package com.sovereigngate.providers;

import java.util.UUID;

/** Identifies a payment to the provider. The provider reference is null when the first call never got an answer. */
public record ProviderVerifyRequest(UUID paymentId, String providerReference) {}
