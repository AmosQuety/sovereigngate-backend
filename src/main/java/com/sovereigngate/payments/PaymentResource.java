package com.sovereigngate.payments;

import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import org.jboss.resteasy.reactive.ResponseStatus;

/** The permission for each operation is checked in {@link PaymentService}. */
@Path("/v1/payments")
@Authenticated
public class PaymentResource {

    @Inject
    PaymentService payments;

    @POST
    @ResponseStatus(201)
    public PaymentResponse create(
            @HeaderParam("Idempotency-Key") @Size(max = 100) String idempotencyKey,
            @NotNull @Valid CreatePaymentRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED, "Send an Idempotency-Key header");
        }
        return payments.create(idempotencyKey, request);
    }

    @GET
    @Path("/{id}")
    public PaymentResponse get(String id) {
        return payments.get(id);
    }

    /** Asks the provider for the latest status. Safe to repeat, so it needs no Idempotency-Key. */
    @POST
    @Path("/{id}/verify")
    public PaymentResponse verify(String id) {
        return payments.verify(id);
    }
}
