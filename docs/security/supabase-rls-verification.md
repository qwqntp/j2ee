# Supabase RLS and grants - manual verification checklist

## Status

**NOT APPLIED, NOT VERIFIED LIVE.** The migration file below was written and reviewed by local
inspection only. No Supabase MCP/CLI is available and browse is offline, so nothing was run
against the Supabase project. The human partner must apply and verify it.

- Migration file: `tour/src/main/resources/db/migration/V12__security_hardening.sql`
- Applied by: Flyway on backend startup (or paste into Supabase SQL Editor once)
- Access model: backend only. RLS is enabled with **zero** policies; `anon` and
  `authenticated` lose all table privileges. There is no `auth.uid()` mapping because app
  accounts are BIGINT and Supabase Auth users are UUID.
- Supabase roles `anon`/`authenticated` are optional: V12 guards the REVOKE and default-
  privilege statements with a `pg_roles` check, so a bare local Postgres without those roles
  no longer fails. Live Supabase still needs the guard to find both roles - see A0.
- **Ownership prerequisite (run A0 BEFORE applying):** the role Flyway connects as must own,
  or be able to ALTER, all 22 tables. `accounts` and `account_roles` come from the pre-Flyway
  `beforeMigrate.sql` baseline and may be owned by a different role on the shared database; if
  so, `ALTER TABLE ... ENABLE ROW LEVEL SECURITY` aborts V12. Transfer ownership in a separate
  step before applying V12 - never by editing an applied migration. A0 was run read-only on 2026-12-02 and passed (all 22 tables owned by `postgres`, `can_alter = t`);
  see `docs/security/production-verification-2026-12-02.md` → Applied → A0. The checklist text above was
  corrected in documentation only; no production object or grant was changed by that correction.
- Do not run `tour/src/main/resources/db/quanlybantour_booking_floor.sql` on this database.

## A0. Preflight: migration role can ALTER every target table (run BEFORE applying V12)

```sql
SELECT c.relname AS tablename,
       pg_get_userbyid(c.relowner) AS owner_role,
       current_user AS migration_role,
       (pg_get_userbyid(c.relowner) = current_user) AS is_owner,
       (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) AS is_superuser,
       pg_has_role(current_user, c.relowner, 'USAGE') AS is_owner_member,
       ((pg_get_userbyid(c.relowner) = current_user)
        OR (SELECT rolsuper FROM pg_roles WHERE rolname = current_user)
        OR pg_has_role(current_user, c.relowner, 'USAGE')) AS can_alter,
       c.relrowsecurity AS rls_enabled
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'accounts', 'account_roles', 'accommodations', 'travel_vehicles', 'tour_guides',
      'tourist_destinations', 'promotions', 'tours', 'tour_images', 'tour_destinations',
      'tour_vehicles', 'invoices', 'invoice_promotions', 'customers', 'tour_departures',
      'bookings', 'travelers', 'payments', 'refunds', 'refresh_tokens', 'auth_tokens',
      'tour_ratings'
  )
ORDER BY c.relname;
```

> **Documentation-only correction (2026-12-02):** the former `has_table_privilege(c.oid, 'ALTER')` expression is not valid PostgreSQL (`ERROR: unrecognized privilege type: "ALTER"`). It is replaced above by the owner/superuser/membership form that was executed read-only on production on 2026-12-02T06:26:42Z and returned `can_alter = t` for all 22 tables (`docs/security/production-verification-2026-12-02.md`, Applied → A0). This edit changes checklist text only; no production object, grant or ownership was changed by it.

Expected: 22 rows with `can_alter = true` (a superuser also qualifies). `is_owner = true` is
the normal Supabase case. If any row has `can_alter = false`, V12 will fail on that table -
most likely `accounts`/`account_roles` from the pre-Flyway baseline. Fix ownership first, then
apply V12. This query also serves as a before/after snapshot: after applying, all 22 rows
should show `rls_enabled = true`.

## A. Confirm the migration ran

```sql
SELECT version, description, success, installed_on
FROM flyway_schema_history
WHERE version = '12'
ORDER BY installed_rank DESC;
```

Expected: one row with `success = true` (version 12). If the migration was applied manually
in the SQL Editor instead of by Flyway, record that here and do not expect a Flyway row.

## B. Confirm RLS is enabled on all 22 application tables

```sql
WITH expected (tablename) AS (
    VALUES ('accounts'), ('account_roles'), ('accommodations'), ('travel_vehicles'),
           ('tour_guides'), ('tourist_destinations'), ('promotions'), ('tours'),
           ('tour_images'), ('tour_destinations'), ('tour_vehicles'), ('invoices'),
           ('invoice_promotions'), ('customers'), ('tour_departures'), ('bookings'),
           ('travelers'), ('payments'), ('refunds'), ('refresh_tokens'), ('auth_tokens'),
           ('tour_ratings')
)
SELECT e.tablename,
       c.relrowsecurity AS rls_enabled,
       c.relforcerowsecurity AS rls_forced
FROM expected e
LEFT JOIN pg_class c
       ON c.relname = e.tablename
      AND c.relnamespace = 'public'::regnamespace
      AND c.relkind IN ('r', 'p')
ORDER BY e.tablename;
```

Expected: 22 rows, every `rls_enabled = true`. `rls_forced = false` is correct - the backend
schema-owner role must bypass RLS. Any `NULL` tablename means the expected table is missing.

## C. Confirm no permissive policies exist for the Data API roles

```sql
SELECT schemaname, tablename, policyname, roles, permissive, cmd
FROM pg_policies
WHERE schemaname = 'public'
  AND (roles IS NULL OR roles::text[] && ARRAY['anon', 'authenticated']);
```

Expected: **0 rows**. `roles IS NULL` means a policy for PUBLIC and is included deliberately.

## D. Confirm anon/authenticated have no table privileges

```sql
SELECT table_schema, table_name, grantee, privilege_type
FROM information_schema.role_table_grants
WHERE table_schema = 'public'
  AND grantee IN ('anon', 'authenticated', 'PUBLIC')
ORDER BY table_name, grantee, privilege_type;
```

Expected: **0 rows**. Schema-level USAGE granted to these roles by Supabase is fine; table
privileges are what matter here.

## E. Confirm future tables stay private

```sql
SELECT defaclrole::regrole AS owner_role, defaclobjtype, defaclacl
FROM pg_default_acl
WHERE defaclnamespace = 'public'::regnamespace;
```

Expected: no `defaclacl` entry for the migration role grants anything to `anon` or
`authenticated`. Entries belonging to other Supabase-managed roles are out of scope unless
those roles create app tables.

## F. Direct SQL Editor probe as the Data API roles

```sql
SET ROLE anon;
SELECT count(*) FROM public.bookings;      -- expect: permission denied for table bookings
SELECT count(*) FROM public.accounts;      -- expect: permission denied for table accounts
RESET ROLE;

SET ROLE authenticated;
SELECT count(*) FROM public.bookings;      -- expect: permission denied for table bookings
SELECT count(*) FROM public.tours;         -- expect: permission denied for table tours
RESET ROLE;
```

Expected: each SELECT fails with a permission error. Zero rows is NOT the proof here - with
revoked grants a permission error is expected. The SQL Editor runs as the owner, which is why
`SET ROLE` is required for this probe.

## G. Data API / PostgREST probe (no real keys in this file)

```text
curl -i 'https://<project-ref>.supabase.co/rest/v1/bookings?select=booking_id' \
  -H 'apikey: <SUPABASE_ANON_KEY>' \
  -H 'Authorization: Bearer <SUPABASE_ANON_KEY>'
```

Repeat with `<SUPABASE_AUTHENTICATED_USER_JWT>` in the Authorization header, and repeat for
`accounts`, `payments`, `invoices` and `tours`. Expected: a non-2xx response or an empty
array - **never** any application rows. Supabase may answer an RLS denial with `[]` rather
than an error; both are acceptable as long as no data is returned.

## H. Confirm the invoice status CHECK was widened

```sql
SELECT conname, pg_get_constraintdef(oid) AS definition
FROM pg_constraint
WHERE conrelid = 'public.invoices'::regclass
  AND contype = 'c'
ORDER BY conname;
```

Expected: `ck_invoice_status` defined over `PAID`, `UNPAID`, `VOID`. Also confirm no second,
differently named status constraint survived from the pre-Flyway baseline:

```sql
SELECT conname, pg_get_constraintdef(oid) AS definition
FROM pg_constraint
WHERE conrelid = 'public.invoices'::regclass
  AND contype = 'c'
  AND pg_get_constraintdef(oid) ILIKE '%status%';
```

If a second constraint still limits `status` to `PAID`/`UNPAID`, Task 10 will fail; identify
its name and widen it in a follow-up migration (V13), never by editing V12 after it is applied.

## I. Backend smoke test (RLS must not block the application)

Start the backend with the Supabase datasource env vars, then confirm:

- `GET /api/tours` returns tour data.
- register/login succeeds and an authenticated booking can be created.
- admin endpoints (e.g. `GET /api/admin/bookings`) still work for an admin account.

If these fail with row-level-security errors, the backend role is not the schema owner and
needs `BYPASSRLS` or an owner change - do not solve it by adding anon/authenticated policies.

## Deployment notes (auth cookies, SameSite and env)

- `app.auth.cookie-secure` (`APP_COOKIE_SECURE`) must be `true` and the `prod` profile active, otherwise the
  backend fails fast at startup.
- `app.auth.cookie-same-site` (`APP_COOKIE_SAME_SITE`) now drives the `SameSite` attribute of the refresh and
  access cookies (and of the `XSRF-TOKEN` cookie via the CSRF repository). Default: `Lax`.
  - Set `APP_COOKIE_SAME_SITE=None` for cross-site production frontends (e.g. a hosted frontend on another
    registrable domain); `None` **requires** `APP_COOKIE_SECURE=true` and is rejected at startup otherwise.
  - Keep `Lax` (or `Strict`) for same-site deployments (localhost dev, same registrable domain).
- No Supabase RLS change is required by the cookie work; the Data API posture above is unchanged.

## Results record (fill in after the human partner applies the migration)

| Check | Result | Evidence (screenshot / query output) | Date |
|---|---|---|---|
| A0 - ownership preflight (before applying) | Pending | | |
| A - migration applied | Pending | | |
| B - RLS on 22 tables | Pending | | |
| C - no permissive policies | Pending | | |
| D - no table grants | Pending | | |
| E - default privileges | Pending | | |
| F - SQL role probes | Pending | | |
| G - Data API probes | Pending | | |
| H - invoice CHECK widened | Pending | | |
| I - backend smoke test | Pending | | |

Sign-off: ____________________  Date: ____________

Until this table is filled in, the correct status is: migration written, live application and
verification NOT DONE.
