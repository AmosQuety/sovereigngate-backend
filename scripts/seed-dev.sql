-- Local development only. Creates one merchant, owned by you, with the sandbox provider connected.
-- Usage, with "sub" from your AuthHub access token:
--   docker compose exec -T postgres psql -U sovereigngate -v owner="'YOUR_SUB'" < scripts/seed-dev.sql
\set ON_ERROR_STOP on
BEGIN;
INSERT INTO merchants (id, name, slug, status, authhub_tenant_id, authhub_client_id)
VALUES ('00000000-0000-0000-0000-000000000001', 'Demo Merchant', 'demo', 'ACTIVE', 'demo-tenant', 'demo-client');
INSERT INTO merchant_users (id, merchant_id, authhub_user_id, role)
VALUES (gen_random_uuid(), '00000000-0000-0000-0000-000000000001', :owner, 'OWNER');
INSERT INTO provider_connections (id, merchant_id, provider, status)
VALUES (gen_random_uuid(), '00000000-0000-0000-0000-000000000001', 'SANDBOX', 'CONNECTED');
COMMIT;
