package com.sovereigngate.payments;

import com.sovereigngate.providers.ProviderType;
import java.util.UUID;

/** A pending payment the reconciliation job has taken for one check. */
record DuePayment(UUID id, UUID merchantId, ProviderType provider, String providerReference) {}
