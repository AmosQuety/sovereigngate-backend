package com.sovereigngate.providers;

import com.sovereigngate.providers.ProviderResult.Outcome;
import io.quarkus.arc.profile.UnlessBuildProfile;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * A pretend provider: the phone number decides the outcome. It is left out of production builds, where it would report
 * payments that never happened.
 */
@ApplicationScoped
@UnlessBuildProfile("prod")
public class SandboxProvider implements PaymentProvider {

    public static final String SUCCEEDS = "256700000001";
    public static final String FAILS = "256700000002";
    public static final String TIMES_OUT = "256700000003";

    @Override
    public ProviderType type() {
        return ProviderType.SANDBOX;
    }

    /** Any other number stays pending, like a customer who has not entered their PIN yet. */
    @Override
    public ProviderResult initiate(ProviderPaymentRequest request) {
        String reference = "sandbox-" + request.paymentId();
        return switch (request.customerPhone()) {
            case SUCCEEDS -> new ProviderResult(Outcome.SUCCESS, reference);
            case FAILS -> new ProviderResult(Outcome.FAILED, reference);
            case TIMES_OUT -> throw new ProviderUnavailableException("Simulated timeout");
            default -> new ProviderResult(Outcome.PENDING, reference);
        };
    }
}
