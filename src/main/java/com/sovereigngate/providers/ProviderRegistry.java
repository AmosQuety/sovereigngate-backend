package com.sovereigngate.providers;

import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

/** Finds the implementation for a provider. A new provider is picked up by adding its class; nothing here changes. */
@ApplicationScoped
public class ProviderRegistry {

    @Inject
    @Any
    Instance<PaymentProvider> providers;

    public PaymentProvider get(ProviderType type) {
        return providers.stream()
                .filter(provider -> provider.type() == type)
                .findFirst()
                .orElseThrow(() ->
                        new ApiException(ErrorCode.PROVIDER_UNAVAILABLE, "This payment provider is not available"));
    }
}
