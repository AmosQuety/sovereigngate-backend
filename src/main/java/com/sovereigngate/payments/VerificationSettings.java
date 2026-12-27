package com.sovereigngate.payments;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;
import java.time.Instant;

/**
 * How the reconciliation job checks pending payments. The wait doubles after each check that finds the payment still
 * pending, up to {@link #maxDelay()}. After {@link #maxAttempts()} checks the job stops and logs the payment for a
 * person to look at; it never marks a payment failed on its own, because the customer may have paid.
 */
@ConfigMapping(prefix = "sovereigngate.verification")
public interface VerificationSettings {

    /** How often the job runs, read by {@link PendingPaymentReconciler}. "off" stops it. */
    @WithDefault("30s")
    String every();

    /** How long after creation the first check happens. A customer usually needs this long to enter their PIN. */
    @WithDefault("PT1M")
    Duration firstCheckAfter();

    @WithDefault("PT1M")
    Duration baseDelay();

    @WithDefault("PT1H")
    Duration maxDelay();

    /** About 15 hours of checks with the defaults. */
    @WithDefault("20")
    int maxAttempts();

    /** Payments checked per run. */
    @WithDefault("50")
    int batchSize();

    /**
     * How long a payment taken by one run is hidden from other runs. If the server stops mid-run, the payment is
     * checked again after this time.
     */
    @WithDefault("PT5M")
    Duration lease();

    /** When the next check is due after {@code attemptsSoFar} checks, or null when the job should stop checking. */
    default Instant nextCheckAfter(int attemptsSoFar, Instant now) {
        if (attemptsSoFar >= maxAttempts()) {
            return null;
        }
        // Capping the exponent first keeps the multiplication from overflowing
        long factor = 1L << Math.min(attemptsSoFar, 30);
        Duration delay = baseDelay().multipliedBy(factor);
        return now.plus(delay.compareTo(maxDelay()) > 0 ? maxDelay() : delay);
    }
}
