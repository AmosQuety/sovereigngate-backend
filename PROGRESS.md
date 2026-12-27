# Progress

Last updated: 2026-12-27

## Now
Verify endpoint and the job that settles pending payments, on branch `feat/verify-pending-payments`.

## Next
1. Merchant onboarding and encrypted provider credentials (AES-256-GCM).
2. MTN MoMo sandbox provider, with initiate and verify.
3. Refunds, then webhook delivery.

## Done recently
- 2026-12-27: `POST /v1/payments/{id}/verify` and `PendingPaymentReconciler`, with backoff and a stop after 20 checks.
- 2026-12-26: full schema; `POST /v1/payments` and `GET /v1/payments/{id}` with idempotency, roles, ledger and audit; 20 tests pass.

## Open questions / blockers
- AuthHub: add `client_id`/`tenant_id` (and an audience) to access tokens. Until then users of several merchants are refused.

## Context to remember
- This repository is public. Design documents and open security points go in `dev/private-docs/sovereigngate`.
- Only Owner and Admin may create payments (decided 2026-12-26).
- The provider call stays outside any database transaction: see README, "How a payment works".
- `dev/SovereignGate.zip` is the original backup.
