package com.sovereigngate.payments;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sovereigngate.providers.SandboxProvider;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.smallrye.jwt.build.Jwt;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PaymentApiTest {

    private static final String PAYMENTS = "/v1/payments";
    private static final String WAITING_CUSTOMER = "256700000009";

    @Inject
    TestMerchants merchants;

    private UUID merchantId;
    private String owner;

    @BeforeEach
    void createMerchant() {
        merchantId = merchants.create("ACTIVE");
        owner = merchants.addMember(merchantId, "OWNER");
    }

    @Test
    void refusesMissingAndRefreshTokens() {
        given().get(PAYMENTS + "/pay_1")
                .then()
                .statusCode(401)
                .body("error.code", equalTo("AUTH_INVALID_TOKEN"))
                .body("error.requestId", notNullValue());
        String refreshToken = Jwt.subject(owner)
                .claim("sid", "session")
                .claim("type", "refresh")
                .sign();
        given().auth().oauth2(refreshToken).get(PAYMENTS + "/pay_1").then().statusCode(401);
    }

    @Test
    void refusesIdTokensAndImpersonationTokens() {
        String idToken = Jwt.subject(owner).audience("another-app").sign();
        given().auth().oauth2(idToken).get(PAYMENTS + "/pay_1").then().statusCode(401);
        String impersonation = Jwt.subject(owner)
                .claim("sid", "session")
                .claim("act", Map.of("sub", "admin"))
                .sign();
        given().auth().oauth2(impersonation).get(PAYMENTS + "/pay_1").then().statusCode(401);
    }

    @Test
    void tellsTheClientWhenATokenHasExpired() {
        long anHourAgo = Instant.now().minusSeconds(3600).getEpochSecond();
        String expired = Jwt.subject(owner)
                .claim("sid", "session")
                .issuedAt(anHourAgo - 900)
                .expiresAt(anHourAgo)
                .sign();
        given().auth()
                .oauth2(expired)
                .get(PAYMENTS + "/pay_1")
                .then()
                .statusCode(401)
                .body("error.code", equalTo("AUTH_TOKEN_EXPIRED"));
    }

    @Test
    void refusesCodesThatAreNotMoney() {
        for (String currency : new String[] {"XXX", "XAU", "ZZZ"}) {
            String body = body(SandboxProvider.SUCCEEDS, "10000").replace("UGX", currency);
            pay(owner, newKey(), body).statusCode(400).body("error.code", equalTo("VALIDATION_FAILED"));
        }
    }

    @Test
    void createsAPendingPaymentThatCanBeReadBack() {
        String id = pay(owner, newKey(), body(WAITING_CUSTOMER, "10000"))
                .statusCode(201)
                .body("id", startsWith("pay_"))
                .body("status", equalTo("pending"))
                .body("provider", equalTo("sandbox"))
                .body("amount", equalTo(10000))
                .body("created_at", notNullValue())
                .extract()
                .path("id");
        read(owner, id).statusCode(200).body("reference", equalTo("ORDER-123"));
        assertEquals(0, merchants.count("ledger_entries", merchantId));
        assertEquals(1, merchants.count("audit_logs", merchantId));
    }

    @Test
    void addsOneLedgerEntryForASuccessfulPayment() {
        pay(owner, newKey(), body(SandboxProvider.SUCCEEDS, "10000"))
                .statusCode(201)
                .body("status", equalTo("success"));
        assertEquals(1, merchants.count("ledger_entries", merchantId));
    }

    @Test
    void reportsARejectedPaymentTheSameWayOnRetry() {
        String key = newKey();
        String body = body(SandboxProvider.FAILS, "10000");
        pay(owner, key, body).statusCode(422).body("error.code", equalTo("PAYMENT_FAILED"));
        pay(owner, key, body).statusCode(422).body("error.code", equalTo("PAYMENT_FAILED"));
        assertEquals(1, merchants.count("payments", merchantId));
        assertEquals(0, merchants.count("ledger_entries", merchantId));
    }

    @Test
    void keepsAPaymentPendingWhenTheProviderTimesOut() {
        pay(owner, newKey(), body(SandboxProvider.TIMES_OUT, "10000"))
                .statusCode(201)
                .body("status", equalTo("pending"));
        assertEquals(0, merchants.count("ledger_entries", merchantId));
    }

    @Test
    void chargesOnceWhenARequestIsRepeated() {
        String key = newKey();
        String first = pay(owner, key, body(SandboxProvider.SUCCEEDS, "10000"))
                .statusCode(201)
                .extract()
                .path("id");
        // 10000.00 is the same amount as 10000, so this is the same request
        String second = pay(owner, key, body(SandboxProvider.SUCCEEDS, "10000.00"))
                .statusCode(201)
                .extract()
                .path("id");
        assertEquals(first, second);
        assertEquals(1, merchants.count("ledger_entries", merchantId));
    }

    @Test
    void chargesOnceWhenRepeatedRequestsArriveTogether() throws Exception {
        String key = newKey();
        String body = body(SandboxProvider.SUCCEEDS, "10000");
        Set<String> ids = new HashSet<>();
        try (var pool = Executors.newFixedThreadPool(10)) {
            var attempts = IntStream.range(0, 10)
                    .mapToObj(i -> pool.submit(() ->
                            pay(owner, key, body).statusCode(201).extract().<String>path("id")))
                    .toList();
            for (Future<String> attempt : attempts) {
                ids.add(attempt.get());
            }
        }
        assertEquals(1, ids.size());
        assertEquals(1, merchants.count("payments", merchantId));
        assertEquals(1, merchants.count("ledger_entries", merchantId));
    }

    @Test
    void refusesAReusedKeyWithADifferentAmount() {
        String key = newKey();
        pay(owner, key, body(WAITING_CUSTOMER, "10000")).statusCode(201);
        pay(owner, key, body(WAITING_CUSTOMER, "20000"))
                .statusCode(422)
                .body("error.code", equalTo("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void letsTwoMerchantsUseTheSameKey() {
        String key = newKey();
        String otherOwner = merchants.addMember(merchants.create("ACTIVE"), "OWNER");
        pay(owner, key, body(WAITING_CUSTOMER, "10000")).statusCode(201);
        pay(otherOwner, key, body(WAITING_CUSTOMER, "20000")).statusCode(201);
    }

    @Test
    void requiresAnIdempotencyKey() {
        given().auth()
                .oauth2(tokenFor(owner))
                .contentType(ContentType.JSON)
                .body(body(WAITING_CUSTOMER, "10000"))
                .post(PAYMENTS)
                .then()
                .statusCode(400)
                .body("error.code", equalTo("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void hidesOtherMerchantsPayments() {
        String id =
                pay(owner, newKey(), body(WAITING_CUSTOMER, "10000")).extract().path("id");
        String outsider = merchants.addMember(merchants.create("ACTIVE"), "OWNER");
        read(outsider, id).statusCode(404).body("error.code", equalTo("PAYMENT_NOT_FOUND"));
        read(owner, "pay_not-a-uuid").statusCode(404).body("error.code", equalTo("PAYMENT_NOT_FOUND"));
    }

    @Test
    void enforcesRoles() {
        String id =
                pay(owner, newKey(), body(WAITING_CUSTOMER, "10000")).extract().path("id");
        String viewer = merchants.addMember(merchantId, "VIEWER");
        read(viewer, id).statusCode(200);
        pay(viewer, newKey(), body(WAITING_CUSTOMER, "10000"))
                .statusCode(403)
                .body("error.code", equalTo("AUTH_FORBIDDEN"));
        read(merchants.addMember(merchantId, "DEVELOPER"), id).statusCode(403);
        read("user-of-no-merchant", id).statusCode(403);
    }

    @Test
    void refusesAUserOfSeveralMerchantsInsteadOfGuessing() {
        merchants.addMember(merchants.create("ACTIVE"), "OWNER", owner);
        pay(owner, newKey(), body(WAITING_CUSTOMER, "10000"))
                .statusCode(403)
                .body("error.code", equalTo("MERCHANT_AMBIGUOUS"));
    }

    @Test
    void refusesASuspendedMerchant() {
        String suspendedOwner = merchants.addMember(merchants.create("SUSPENDED"), "OWNER");
        pay(suspendedOwner, newKey(), body(WAITING_CUSTOMER, "10000"))
                .statusCode(403)
                .body("error.code", equalTo("MERCHANT_SUSPENDED"));
    }

    @Test
    void refusesInvalidAmountsAndUnknownFields() {
        for (String amount : new String[] {"0", "-1", "100.50", "0.001", "null", "\"abc\""}) {
            pay(owner, newKey(), body(WAITING_CUSTOMER, amount))
                    .statusCode(400)
                    .body("error.code", equalTo("VALIDATION_FAILED"));
        }
        String misspelt = body(WAITING_CUSTOMER, "10000").replace("\"reference\"", "\"refrence\"");
        pay(owner, newKey(), misspelt).statusCode(400);
        assertEquals(0, merchants.count("payments", merchantId));
    }

    @Test
    void releasesTheKeyWhenTheProviderIsNotConnected() {
        merchants.execute("UPDATE provider_connections SET status = 'DISCONNECTED' WHERE merchant_id = ?1", merchantId);
        pay(owner, newKey(), body(WAITING_CUSTOMER, "10000"))
                .statusCode(409)
                .body("error.code", equalTo("PROVIDER_NOT_CONNECTED"));
        assertEquals(0, merchants.count("idempotency_keys", merchantId));
    }

    @Test
    void refusesChangesToTheLedger() {
        pay(owner, newKey(), body(SandboxProvider.SUCCEEDS, "10000")).statusCode(201);
        assertThrows(
                RuntimeException.class,
                () -> merchants.execute("UPDATE ledger_entries SET amount = 1 WHERE merchant_id = ?1", merchantId));
        assertThrows(
                RuntimeException.class,
                () -> merchants.execute("DELETE FROM ledger_entries WHERE merchant_id = ?1", merchantId));
    }

    private static ValidatableResponse pay(String user, String key, String body) {
        return given().auth()
                .oauth2(tokenFor(user))
                .header("Idempotency-Key", key)
                .contentType(ContentType.JSON)
                .body(body)
                .post(PAYMENTS)
                .then();
    }

    private static ValidatableResponse read(String user, String id) {
        return given().auth().oauth2(tokenFor(user)).get(PAYMENTS + "/" + id).then();
    }

    private static String body(String phone, String amount) {
        return """
                {"provider": "sandbox", "amount": %s, "currency": "UGX",
                 "customer": {"phone": "%s"}, "reference": "ORDER-123"}""".formatted(amount, phone);
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    private static String tokenFor(String user) {
        return Jwt.subject(user).claim("sid", "session").sign();
    }
}
