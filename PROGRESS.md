# Progress

Last updated: 2026-12-26 21:00

## Now
Backend scaffold finished: create and get payment work with the sandbox provider. In git on `main`, no remote yet.

## Next
1. Create a remote repository and push.
2. Verify endpoint and a job that settles pending payments.
3. Merchant onboarding and encrypted provider credentials (AES-256-GCM).
4. MTN MoMo sandbox provider.
5. Refunds, then webhook delivery.

## Done recently
- 2026-12-26: moved docs from `dev/SovereignGate`; full schema; `POST /v1/payments` and `GET /v1/payments/{id}` with idempotency, roles, ledger and audit; 20 tests pass.

## Open questions / blockers
- AuthHub: add `client_id`/`tenant_id` (and an audience) to access tokens. Until then users of several merchants are refused.

## Context to remember
- Only Owner and Admin may create payments (decided 2026-12-26).
- The provider call stays outside any database transaction: see README, "How a payment works".
- `dev/SovereignGate.zip` is the original backup.
