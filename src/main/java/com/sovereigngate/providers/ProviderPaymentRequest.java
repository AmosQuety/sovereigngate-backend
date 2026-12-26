package com.sovereigngate.providers;

import java.math.BigDecimal;
import java.util.UUID;

public record ProviderPaymentRequest(UUID paymentId, BigDecimal amount, String currency, String customerPhone) {

    /** Leaves out the phone number, so logging a request cannot leak personal data. */
    @Override
    public String toString() {
        return "ProviderPaymentRequest[paymentId=" + paymentId + "]";
    }
}
