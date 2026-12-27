package com.sovereigngate.providers;

import com.sovereigngate.providers.ProviderResult.Outcome;
import io.quarkus.arc.profile.UnlessBuildProfile;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A pretend provider: the phone number decides the outcome. It is left out of production builds, where it would report
 * payments that never happened.
 *
 * <p>It remembers in memory what a later verification should report, so after a restart every earlier sandbox payment
 * simply stays pending.
 */
@ApplicationScoped
@UnlessBuildProfile("prod")
public class SandboxProvider implements PaymentProvider {

    public static final String SUCCEEDS = "256700000001";
    public static final String FAILS = "256700000002";
    /** No answer at first, but the customer did pay: verification reports success. */
    public static final String TIMES_OUT = "256700000003";
    /** Pending at first; verification reports success. */
    public static final String SUCCEEDS_LATER = "256700000004";
    /** Pending at first; verification reports that the customer declined. */
    public static final String FAILS_LATER = "256700000005";
    /** Pending at first; every verification also gets no answer. */
    public static final String NEVER_ANSWERS = "256700000006";

    private final Map<UUID, Outcome> laterOutcomes = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> unreachable = new ConcurrentHashMap<>();

    @Override
    public ProviderType type() {
        return ProviderType.SANDBOX;
    }

    /** Any other number stays pending, like a customer who has not entered their PIN yet. */
    @Override
    public ProviderResult initiate(ProviderPaymentRequest request) {
        String reference = reference(request.paymentId());
        return switch (request.customerPhone()) {
            case SUCCEEDS -> new ProviderResult(Outcome.SUCCESS, reference);
            case FAILS -> new ProviderResult(Outcome.FAILED, reference);
            case TIMES_OUT -> {
                laterOutcomes.put(request.paymentId(), Outcome.SUCCESS);
                throw new ProviderUnavailableException("Simulated timeout");
            }
            case SUCCEEDS_LATER -> pendingThen(request.paymentId(), Outcome.SUCCESS);
            case FAILS_LATER -> pendingThen(request.paymentId(), Outcome.FAILED);
            case NEVER_ANSWERS -> {
                unreachable.put(request.paymentId(), true);
                yield new ProviderResult(Outcome.PENDING, reference);
            }
            default -> new ProviderResult(Outcome.PENDING, reference);
        };
    }

    @Override
    public ProviderResult verify(ProviderVerifyRequest request) {
        if (unreachable.containsKey(request.paymentId())) {
            throw new ProviderUnavailableException("Simulated timeout");
        }
        Outcome outcome = laterOutcomes.getOrDefault(request.paymentId(), Outcome.PENDING);
        return new ProviderResult(outcome, reference(request.paymentId()));
    }

    private ProviderResult pendingThen(UUID paymentId, Outcome later) {
        laterOutcomes.put(paymentId, later);
        return new ProviderResult(Outcome.PENDING, reference(paymentId));
    }

    private static String reference(UUID paymentId) {
        return "sandbox-" + paymentId;
    }
}
