-- When the reconciliation job should next ask the provider about a pending payment, and how often it has asked.
-- A payment with a final status has no next check.
ALTER TABLE payments
    ADD COLUMN next_verify_at  timestamptz,
    ADD COLUMN verify_attempts integer NOT NULL DEFAULT 0 CHECK (verify_attempts >= 0);

UPDATE payments SET next_verify_at = now() WHERE status = 'PENDING';

ALTER TABLE payments
    ADD CONSTRAINT payments_only_pending_are_checked CHECK (status = 'PENDING' OR next_verify_at IS NULL);

-- The job reads only pending payments that are due
CREATE INDEX payments_verify_due_idx ON payments (next_verify_at) WHERE status = 'PENDING';
