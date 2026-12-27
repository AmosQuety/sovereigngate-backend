# SovereignGate backend

One payment API in front of MTN MoMo, Airtel Money and Flutterwave. Java 25, Quarkus 3.33 and PostgreSQL. AuthHub
handles sign-in; this service decides what each user may do.

**No real provider is connected yet.** Payments run against a sandbox provider that moves no money and is left out of
production builds.

## Run it

```bash
docker compose up -d     # PostgreSQL on port 5434
mvn quarkus:dev          # http://localhost:4000, reloads when you save
```

Then create a merchant that you own. `sub` comes from your AuthHub access token:

```bash
docker compose exec -T postgres psql -U sovereigngate -v owner="'YOUR_SUB'" < scripts/seed-dev.sql
```

```bash
curl -X POST localhost:4000/v1/payments \
  -H "Authorization: Bearer $TOKEN" -H "Idempotency-Key: $(uuidgen)" -H "Content-Type: application/json" \
  -d '{"provider":"sandbox","amount":10000,"currency":"UGX","customer":{"phone":"256700000001"},"reference":"ORDER-1"}'
```

| Sandbox phone | Result |
|---|---|
| 256700000001 | Success |
| 256700000002 | Rejected by the provider |
| 256700000003 | Provider times out; the payment stays pending, and a check later finds it paid |
| 256700000004 | Pending; a check later finds it paid |
| 256700000005 | Pending; a check later finds the customer declined |
| 256700000006 | Pending; every check also gets no answer |
| Any other | Pending |

- API browser: http://localhost:4000/q/swagger-ui
- Health: `/q/health`

```bash
mvn verify               # tests and format check; Docker must be running
mvn spotless:apply       # fix formatting
```

If Maven fails because your own settings point to a proxy you cannot reach, add `-s <file>`, where the file holds only
`<settings/>`.

If Docker Desktop is stopped, run `export DOCKER_HOST=unix:///var/run/docker.sock` to use the system Docker engine.

## How a payment works

1. `MerchantAccess` finds the caller's merchant and checks their permission.
2. `PaymentStore.open` saves the idempotency key, payment, history and audit entry in **one transaction**.
3. `PaymentService` calls the provider **outside any transaction**. The payment is already saved, so a crash cannot lose
   it, and a slow provider does not hold a database connection.
4. `PaymentStore.settle` saves the answer. On success, the ledger entry is saved in the same transaction.

If the provider gives no clear answer, the payment stays `pending`. It is never marked failed, because the customer may
have paid. Repeating a request with the same `Idempotency-Key` returns the first payment and does not call the provider
again.

The database itself refuses changes to `ledger_entries`, `payment_events` and `audit_logs`.

## How a pending payment is settled

- `POST /v1/payments/{id}/verify` asks the provider now and returns the payment with its latest status. Any role that
  can read payments may ask. A payment that is already final is returned without calling the provider. If the provider
  does not answer, the reply is `503 PROVIDER_UNAVAILABLE` and nothing changes.
- `PendingPaymentReconciler` runs every 30 seconds and checks the pending payments that are due: the first check one
  minute after creation, then 2, 4, 8 minutes and so on, up to one hour apart. After 20 checks it stops and logs the
  payment for a person to look at. It never marks a payment failed on its own.
- Several servers can run the job at once: each takes its batch with `FOR UPDATE SKIP LOCKED`.
- The timings are in `VerificationSettings`, under `sovereigngate.verification` in `application.properties`.

To add a provider, write one class that implements `PaymentProvider`. `ProviderRegistry` finds it.

## Where this differs from the design documents

The design documents are in a private repository. Paths such as `docs/...` in the code refer to them.

- **Quarkus** instead of NestJS and Prisma. Each NestJS module is a package under `com.sovereigngate`.
- **Merchant lookup:** the design uses `client_id` from the token, but AuthHub access tokens do not contain it. The
  merchant comes from the user's membership, and users in several merchants are refused. Only `MerchantAccess` changes
  when AuthHub adds the claim.
- **Events:** saved in the `events` table instead of Redis and BullMQ. The job that delivers them comes with webhooks.
- **Ledger:** the simple add-only version is included now. The Prisma document wanted to wait for v2.
- **Creating payments:** Owner and Admin only (confirmed 2026-12-26). The RBAC document does not say; see `MerchantRole`.
- **Customer phone:** sent to the provider but not stored.
