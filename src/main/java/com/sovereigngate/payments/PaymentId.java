package com.sovereigngate.payments;

import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import java.util.UUID;

/** The public form of a payment id: "pay_" followed by the UUID. */
final class PaymentId {

    private static final String PREFIX = "pay_";

    private PaymentId() {}

    static String format(UUID id) {
        return PREFIX + id;
    }

    /** A malformed id gets the same answer as an unknown one. */
    static UUID parse(String publicId) {
        if (!publicId.startsWith(PREFIX)) {
            throw notFound();
        }
        try {
            return UUID.fromString(publicId.substring(PREFIX.length()));
        } catch (IllegalArgumentException malformed) {
            throw notFound();
        }
    }

    static ApiException notFound() {
        return new ApiException(ErrorCode.PAYMENT_NOT_FOUND, "Payment not found");
    }
}
