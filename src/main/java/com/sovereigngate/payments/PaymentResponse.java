package com.sovereigngate.payments;

import com.sovereigngate.providers.ProviderType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Currency;

public record PaymentResponse(
        String id,
        PaymentStatus status,
        ProviderType provider,
        BigDecimal amount,
        String currency,
        String reference,
        Instant createdAt) {

    static PaymentResponse from(Payment payment) {
        // The column always has two decimals; the response uses the currency's own
        int decimals = Currency.getInstance(payment.getCurrency()).getDefaultFractionDigits();
        return new PaymentResponse(
                PaymentId.format(payment.getId()),
                payment.getStatus(),
                payment.getProvider(),
                payment.getAmount().setScale(decimals, RoundingMode.UNNECESSARY),
                payment.getCurrency(),
                payment.getReference(),
                payment.getCreatedAt());
    }
}
