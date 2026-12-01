-- V12 - Supabase defence in depth: deny Data API access, enable RLS, widen invoice statuses.
--
-- Access model: BACKEND ONLY. App accounts are BIGINT while Supabase Auth users are UUID,
-- so there is no auth.uid() ownership mapping and no meaningful row policy for anon or
-- authenticated. The backend connects as the schema-owner role and therefore bypasses RLS.
-- RLS (with zero policies) plus grant revocation protects the Supabase Data API path.
--
-- Additive only: no applied migration V1-V11 is edited. The Supabase roles anon and
-- authenticated are guarded below: revocation is skipped (with a NOTICE) on bare Postgres
-- databases that do not have them. Do NOT add permissive policies to those roles here.

-- 1. Enable RLS on every application table in public (22 explicit statements; tables are
--    never enumerated dynamically).
--    ENABLE, not FORCE: the schema-owner backend role must keep its normal access.
ALTER TABLE public.accounts ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.account_roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.accommodations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.travel_vehicles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tour_guides ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tourist_destinations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.promotions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tours ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tour_images ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tour_destinations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tour_vehicles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.invoices ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.invoice_promotions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.customers ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tour_departures ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.bookings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.travelers ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.refunds ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.refresh_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.auth_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tour_ratings ENABLE ROW LEVEL SECURITY;

-- 2. Revoke table privileges from whichever Supabase Data API roles exist. In PostgreSQL
--    ALL TABLES also covers views in the schema. The role-existence guard keeps this
--    migration runnable on a bare Postgres; it never enumerates tables dynamically.
--    No permissive policy is created for either role.
DO $v12_roles$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname IN ('anon', 'authenticated')) THEN
        RAISE NOTICE 'V12: roles anon/authenticated absent; skipping Data API grant revocation';
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA public FROM %I', 'anon');
        EXECUTE format(
            'ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM %I', 'anon');
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA public FROM %I', 'authenticated');
        EXECUTE format(
            'ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM %I',
            'authenticated');
    END IF;
END
$v12_roles$;

-- 3. Widen the invoice status CHECK to allow VOID (needed by Task 10). This is a superset
--    of the old values, so existing PAID/UNPAID rows remain valid. Drop/re-add is required
--    because PostgreSQL CHECK constraints cannot be altered in place.
ALTER TABLE public.invoices DROP CONSTRAINT IF EXISTS ck_invoice_status;
ALTER TABLE public.invoices
    ADD CONSTRAINT ck_invoice_status CHECK (status IN ('PAID', 'UNPAID', 'VOID'));
