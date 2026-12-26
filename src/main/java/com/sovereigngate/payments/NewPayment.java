package com.sovereigngate.payments;

import com.sovereigngate.providers.ProviderType;
import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Currency;
import java.util.HexFormat;

/** A payment request whose amount has been checked against its currency. */
record NewPayment(ProviderType provider, BigDecimal amount, String currency, String customerPhone, String reference) {

    static NewPayment from(CreatePaymentRequest request) {
        return new NewPayment(
                request.provider(),
                inCurrencyUnits(request.amount(), request.currency()),
                request.currency(),
                request.customer().phone(),
                request.reference());
    }

    /** Identifies the content of the request, so a reused Idempotency-Key with different content can be refused. */
    String fingerprint() {
        // Validation keeps the separator out of every field, so two different requests cannot produce the same text
        String content = String.join(
                "|", "payment", provider.name(), amount.toPlainString(), currency, customerPhone, reference);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Every Java runtime must provide SHA-256", impossible);
        }
    }

    /** Refuses amounts the currency cannot express, such as half a shilling. Rounding would change what is charged. */
    private static BigDecimal inCurrencyUnits(BigDecimal amount, String currencyCode) {
        try {
            return amount.setScale(decimalsOf(currencyCode), RoundingMode.UNNECESSARY);
        } catch (ArithmeticException tooPrecise) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The amount has too many decimals for this currency");
        }
    }

    private static int decimalsOf(String currencyCode) {
        int decimals;
        try {
            decimals = Currency.getInstance(currencyCode).getDefaultFractionDigits();
        } catch (IllegalArgumentException unknownCode) {
            throw unknownCurrency();
        }
        // Codes that are not money, such as XAU (gold) and XXX (no currency), report -1
        if (decimals < 0) {
            throw unknownCurrency();
        }
        return decimals;
    }

    private static ApiException unknownCurrency() {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "Unknown currency");
    }
}
