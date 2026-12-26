package com.sovereigngate.shared.error;

/**
 * Every error code the API can return, with its HTTP status (docs/sovereigngate-error-catalog.md). Merchants' code
 * switches on the name, so do not rename one.
 */
public enum ErrorCode {
    VALIDATION_FAILED(400),
    INTERNAL_ERROR(500),

    AUTH_INVALID_TOKEN(401),
    AUTH_TOKEN_EXPIRED(401),
    AUTH_FORBIDDEN(403),
    AUTH_SCOPE_REQUIRED(403),

    MERCHANT_NOT_FOUND(404),
    MERCHANT_SUSPENDED(403),
    MERCHANT_ARCHIVED(403),
    MERCHANT_NOT_ACTIVE(403),
    MERCHANT_AMBIGUOUS(403),

    PROVIDER_NOT_CONNECTED(409),
    PROVIDER_UNAVAILABLE(503),
    PROVIDER_TIMEOUT(504),
    PROVIDER_AUTH_FAILED(502),

    PAYMENT_NOT_FOUND(404),
    PAYMENT_ALREADY_COMPLETED(409),
    PAYMENT_ALREADY_REFUNDED(409),
    PAYMENT_FAILED(422),

    REFUND_NOT_FOUND(404),
    REFUND_AMOUNT_EXCEEDED(422),
    REFUND_FAILED(422),

    CHECKOUT_EXPIRED(410),
    CHECKOUT_NOT_FOUND(404),

    WEBHOOK_NOT_FOUND(404),
    WEBHOOK_SIGNATURE_INVALID(401),
    WEBHOOK_DELIVERY_FAILED(502),

    API_KEY_INVALID(401),
    API_KEY_EXPIRED(401),
    API_KEY_REVOKED(401),

    IDEMPOTENCY_KEY_REQUIRED(400),
    IDEMPOTENCY_KEY_REUSED(422),

    DATABASE_UNAVAILABLE(503),
    CACHE_UNAVAILABLE(503),
    QUEUE_UNAVAILABLE(503);

    private final int status;

    ErrorCode(int status) {
        this.status = status;
    }

    public int status() {
        return status;
    }
}
