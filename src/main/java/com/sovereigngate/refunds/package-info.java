/**
 * Not built yet. Full and partial refunds. Lock the payment before adding up its earlier refunds, or two refunds at once could return
 * more than was paid. Requires an Idempotency-Key and adds a negative ledger entry. Table: refunds.
 */
package com.sovereigngate.refunds;
