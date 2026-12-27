package com.sovereigngate.payments;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sovereigngate.providers.SandboxProvider;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.smallrye.jwt.build.Jwt;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PaymentVerificationTest {

    private static final String PAYMENTS = "/v1/payments";
    private static final String WAITING_CUSTOMER = "256700000009";

    @Inject
    TestMerchants merchants;

    @Inject
    PendingPaymentReconciler reconciler;

    @Inject
    EntityManager entityManager;

    private UUID merchantId;
    private String owner;

    @BeforeEach
    void createMerchant() {
        merchantId = merchants.create("ACTIVE");
        owner = merchants.addMember(merchantId, "OWNER");
    }

    @Test
    void verifyingSettlesAPaymentTheCustomerApprovedLater() {
        String id = createPending(SandboxProvider.SUCCEEDS_LATER);
        verify(owner, id).statusCode(200).body("status", equalTo("success"));
        assertEquals(1, merchants.count("ledger_entries", merchantId));
        // A second request finds the final status and adds nothing
        verify(owner, id).statusCode(200).body("status", equalTo("success"));
        assertEquals(1, merchants.count("ledger_entries", merchantId));
        assertEquals(1, eventCount(id, "payment.completed"));
    }

    @Test
    void verifyingReportsADeclinedPaymentWithoutAnError() {
        String id = createPending(SandboxProvider.FAILS_LATER);
        verify(owner, id).statusCode(200).body("status", equalTo("failed"));
        read(owner, id).body("status", equalTo("failed"));
        assertEquals(0, merchants.count("ledger_entries", merchantId));
    }

    @Test
    void verifyingAPaymentThatIsStillWaitingAddsNoEvent() {
        String id = createPending(WAITING_CUSTOMER);
        verify(owner, id).statusCode(200).body("status", equalTo("pending"));
        assertEquals(1, eventCount(id, "payment.pending"));
        // A merchant's own check does not use up the job's attempts
        assertEquals(0, this.<Integer>column(id, "verify_attempts"));
    }

    @Test
    void findsOutThatATimedOutPaymentWasPaid() {
        String id = createPending(SandboxProvider.TIMES_OUT);
        assertNull(column(id, "provider_reference"));
        verify(owner, id).statusCode(200).body("status", equalTo("success"));
        assertEquals("sandbox-" + id.substring("pay_".length()), column(id, "provider_reference"));
    }

    @Test
    void saysSoWhenTheProviderDoesNotAnswer() {
        String id = createPending(SandboxProvider.NEVER_ANSWERS);
        verify(owner, id).statusCode(503).body("error.code", equalTo("PROVIDER_UNAVAILABLE"));
        read(owner, id).body("status", equalTo("pending"));
    }

    @Test
    void letsReadOnlyRolesVerifyButHidesOtherMerchantsPayments() {
        String id = createPending(SandboxProvider.SUCCEEDS_LATER);
        verify(merchants.addMember(merchantId, "DEVELOPER"), id).statusCode(403);
        String outsider = merchants.addMember(merchants.create("ACTIVE"), "OWNER");
        verify(outsider, id).statusCode(404).body("error.code", equalTo("PAYMENT_NOT_FOUND"));
        verify(merchants.addMember(merchantId, "VIEWER"), id).statusCode(200).body("status", equalTo("success"));
    }

    @Test
    void theJobSettlesPendingPayments() {
        String approved = createPending(SandboxProvider.SUCCEEDS_LATER);
        String declined = createPending(SandboxProvider.FAILS_LATER);
        String timedOut = createPending(SandboxProvider.TIMES_OUT);
        reconcileUntilNothingIsDue();
        read(owner, approved).body("status", equalTo("success"));
        read(owner, declined).body("status", equalTo("failed"));
        read(owner, timedOut).body("status", equalTo("success"));
        assertEquals(2, merchants.count("ledger_entries", merchantId));
        assertNull(column(approved, "next_verify_at"));
    }

    @Test
    void theJobStopsAfterTheLastAttemptButNeverMarksAPaymentFailed() {
        String unanswered = createPending(SandboxProvider.NEVER_ANSWERS);
        String waiting = createPending(WAITING_CUSTOMER);
        reconcileUntilNothingIsDue();
        for (String id : new String[] {unanswered, waiting}) {
            read(owner, id).body("status", equalTo("pending"));
            // max-attempts is 3 in the test profile
            assertEquals(3, this.<Integer>column(id, "verify_attempts"));
            assertNull(column(id, "next_verify_at"));
        }
        assertEquals(0, merchants.count("ledger_entries", merchantId));
    }

    @Test
    void aPaymentSettledByTheFirstCallIsNeverChecked() {
        String id = given().auth()
                .oauth2(tokenFor(owner))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(body(SandboxProvider.SUCCEEDS))
                .post(PAYMENTS)
                .then()
                .statusCode(201)
                .extract()
                .path("id");
        assertNull(column(id, "next_verify_at"));
    }

    @Test
    void theDatabaseRefusesACheckTimeOnAFinalPayment() {
        String id = createPending(SandboxProvider.SUCCEEDS_LATER);
        verify(owner, id).statusCode(200);
        boolean refused = false;
        try {
            merchants.execute("UPDATE payments SET next_verify_at = now() WHERE id = ?1", uuid(id));
        } catch (RuntimeException expected) {
            refused = true;
        }
        assertTrue(refused);
    }

    /** Other tests leave due payments too; max-attempts keeps this loop finite. */
    private void reconcileUntilNothingIsDue() {
        for (int run = 0; run < 1000; run++) {
            if (reconciler.checkDuePayments() == 0) {
                return;
            }
        }
        throw new AssertionError("The job never ran out of due payments");
    }

    private String createPending(String phone) {
        return given().auth()
                .oauth2(tokenFor(owner))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(body(phone))
                .post(PAYMENTS)
                .then()
                .statusCode(201)
                .body("status", equalTo("pending"))
                .extract()
                .path("id");
    }

    private static ValidatableResponse verify(String user, String id) {
        return given().auth()
                .oauth2(tokenFor(user))
                .post(PAYMENTS + "/" + id + "/verify")
                .then();
    }

    private static ValidatableResponse read(String user, String id) {
        return given().auth().oauth2(tokenFor(user)).get(PAYMENTS + "/" + id).then();
    }

    private long eventCount(String id, String type) {
        return QuarkusTransaction.requiringNew()
                .call(() -> ((Number) entityManager
                                .createNativeQuery(
                                        "SELECT count(*) FROM payment_events WHERE payment_id = ?1 AND type = ?2")
                                .setParameter(1, uuid(id))
                                .setParameter(2, type)
                                .getSingleResult())
                        .longValue());
    }

    @SuppressWarnings("unchecked")
    private <T> T column(String id, String name) {
        return QuarkusTransaction.requiringNew().call(() -> (T) entityManager
                .createNativeQuery("SELECT " + name + " FROM payments WHERE id = ?1")
                .setParameter(1, uuid(id))
                .getSingleResult());
    }

    private static UUID uuid(String publicId) {
        return UUID.fromString(publicId.substring("pay_".length()));
    }

    private static String body(String phone) {
        return """
                {"provider": "sandbox", "amount": 10000, "currency": "UGX",
                 "customer": {"phone": "%s"}, "reference": "ORDER-123"}""".formatted(phone);
    }

    private static String tokenFor(String user) {
        return Jwt.subject(user).claim("sid", "session").sign();
    }
}
