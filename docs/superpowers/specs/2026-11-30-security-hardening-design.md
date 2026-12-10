# Security hardening design — 2026-11-30

## Intent and why

The 28/11 feature audit (`docs/feature-audit-2026-11-28.md`, §4.2 and §6 P0/P1) found that the app has broad
permission checks but several correctness/security gaps that make it unsafe to expose:

- the 15-minute access JWT freezes `role`/`status` at login, so a disabled account, a downgraded role, or a
  password change does not take effect until the token expires;
- the access token lives in `localStorage` on the frontend;
- email verification is issued but never enforced on login or booking;
- privileged payment writes can record `SUCCESS` larger than the booking total;
- generic `PUT /api/bookings/{id}` accepts any status transition and can desynchronise `travelers`;
- refund status can be jumped arbitrarily; rate limits miss booking/payment; expired `auth_tokens` are never
  cleaned; Swagger is public in production; the refresh cookie defaults to `secure=false`.

This project closes **those security gaps** using the stack already in place: Supabase-hosted PostgreSQL
(database + row-level security as defence in depth) and Spring Security (authorization at the API boundary).
The goal is "safe to demo / safe to put behind a deployment review", not "certified production".

## Goals

1. **G1 — live authorization.** Every authenticated request derives role/status/email verification from the
   current database row, not from JWT claims. Old JWTs lose privileges immediately.
2. **G2 — no token in `localStorage`.** Access token moves to an HttpOnly cookie alongside the refresh cookie;
   the frontend sends no `Authorization` header and protects state-changing calls with CSRF. Bearer auth stays
   supported for scripts/tests.
3. **G3 — email verification policy enforced** at login and booking creation behind a config flag.
4. **G4 — payment caps.** No path can make the sum of `SUCCESS` payments exceed the booking total.
5. **G5 — booking state machine.** Generic booking PUT only allows legal transitions; illegal `guestCount`
   changes are rejected rather than silently desynchronising travelers.
6. **G6 — refund state machine.** `REQUESTED → APPROVED → DONE` / `REJECTED` enforced at the backend.
7. **G7 — Supabase RLS / grants.** Exposed app tables are not reachable by Supabase `anon`/`authenticated`
   roles; RLS is enabled as defence in depth; backend continues to use its own DB role.
8. **G8 — config hardening.** Swagger off by default outside dev; cookie `Secure` in production; rate limits
   for booking/payment/VNPay; periodic cleanup of `auth_tokens`.
9. **G9 — small correctness fixes** that are security-adjacent: invoice void on cancellation, no PII in public
   rating responses, booking cutoff and guest cap.

## Non-goals

- **No migration to Supabase Auth / GoTrue.** That is a separate, larger project (approach B below).
- No real refund transfer, no live VNPay/SMTP verification, no new customer/admin screens.
- No changes to applied Flyway migrations `V1`–`V11`; new schema work goes in `V12`+.
- No commit or push without explicit permission.
- No claims of production readiness without a real-environment integration run.

## Constraints

- The backend connects to Supabase Postgres as the schema owner, so it bypasses RLS. RLS therefore protects
  the **Data API / PostgREST** path, not the backend. Because the app's accounts are `BIGINT` and Supabase Auth
  users are `UUID`, there is no `auth.uid()` mapping; the correct access model here is "backend only", so the
  migration denies all access to `anon`/`authenticated` and enables RLS with no permissive policies.
- There is no Supabase MCP server, no Supabase CLI, and the browse browser is currently offline. I can write
  the code and migration; applying/verifying live Supabase settings needs the user to reconnect the browser or
  run SQL in the dashboard.
- Frontend is Next.js 16 with breaking changes; follow `fe-tour/AGENTS.md` and the local Next docs before
  editing auth helpers.
- Tests require a running PostgreSQL; DB-free unit tests are the only ones runnable here.

## Approaches

| Approach | Summary | Trade-off | Verdict |
|---|---|---|---|
| **A. Harden in place + Supabase RLS** | Keep custom JWT/refresh auth; add DB-backed principal, HttpOnly access cookie + CSRF, policy enforcement in services, and RLS/grants in Supabase | Incremental, testable, closes every listed gap without a risky identity rewrite | **Chosen** |
| B. Move identity to Supabase Auth | Replace register/login/refresh with GoTrue + `@supabase/ssr`; Spring validates Supabase JWTs and `app_metadata` roles | Removes localStorage tokens structurally, but migrates many endpoints and needs dashboard config (redirect URLs, SMTP, providers) | Deferred — separate project |
| C. Spring Security only, no RLS | API hardening alone | Leaves the Supabase Data API path unguarded if tables are ever exposed | Rejected |

## Design

### 1. DB-backed principal (`JwtAuthenticationFilter` + new `CurrentAccountService`)

- `JwtService.parse()` keeps verifying signature/expiry and returns an `AuthPrincipal(id, username)`;
  the `role` claim is retained only for backwards compatibility and is no longer trusted.
- New `CurrentAccountService.load(Long id)` reads `Account` (and its `AccountRole`) and returns a fresh
  `AuthPrincipal` carrying `role`, `status`, and `emailVerified`.
- `JwtAuthenticationFilter`:
  1. obtain token from `Authorization: Bearer …` (existing clients/tests) **or** the `access_token` cookie;
  2. parse it;
  3. load the current account via `CurrentAccountService`;
  4. reject with 401 when the account is gone, `status != ACTIVE`, or the token subject no longer matches;
  5. build authorities from the **DB** role.
- Result: changing password/reset, locking an account, or lowering a role takes effect on the next request;
  logout/revocation no longer needs a JWT denylist.

### 2. Access token in HttpOnly cookie + CSRF

- `AuthCookieService` gains an `access_token` cookie: `HttpOnly`, `Secure` from `app.auth.cookie-secure`,
  `SameSite=Lax` (configurable to `None` for cross-site production), path `/api`.
- `AuthResponse` gains a `csrfToken`; `AuthController.withCookie()` sets both cookies and returns the CSRF
  token. Login/register/google/refresh/change-password all issue it.
- **Builder call — single CSRF source of truth:** the token returned in `AuthResponse` *is* the token stored by
  the backend's cookie-backed `CsrfTokenRepository` and sent in `X-XSRF-TOKEN`. There is no second contract:
  the repository is seeded with that exact value on every auth write, so the JSON token and the cookie always
  match. The frontend keeps that token in memory (or a plain localStorage key — it is not a secret).
- **Builder call — CSRF matcher:** CSRF is required for state-changing requests when **either** the
  `access_token` or the `refresh_token` cookie is present. This closes the gap where an expired access cookie
  leaves `/api/auth/refresh` (which mints a new session) unguarded; refresh rotates the CSRF token too.
  Stateless Bearer clients without auth cookies remain exempt.
- `JwtAuthenticationFilter` reads the access cookie as a fallback.
- Frontend `lib/session.ts`: stop storing the token; keep the public `Account` only. `AuthSession` drops/empties
  `accessToken`. `lib/api.ts`: stop sending `Authorization`; send `X-XSRF-TOKEN` (obtained from the auth response
  and kept in memory/localStorage — it is not a secret) on every mutating request. All callers that pass
  `session.accessToken` are updated mechanically. Cross-origin note: `credentials: "include"` already set;
  production needs `SameSite=None; Secure` and matching CORS.
- **Decision — force re-login on deploy:** the frontend does not read the old `localStorage` token and does not
  add a compatibility fallback; users sign in again to obtain the access cookie. This guarantees no lingering
  localStorage token. The old key is simply ignored/cleared.
- Bearer support remains, so existing backend tests and API consumers are unaffected.

### 3. Email verification enforcement

- New property `app.auth.require-email-verification` (default `true`; tests/dev may set `false`).
- `AuthService.login` rejects `403 Email not verified` when the flag is on and `emailVerified != 1`.
- `BookingService.create` applies the same check against the authenticated account.
- Google sign-in already enforces `email_verified`; no change there.
- **Decision — enforce immediately with a recovery path:** the flag is on for existing accounts too. Add a
  resend-verification endpoint (`POST /api/auth/resend-verification`, rate-limited, same generic response as
  forgot-password) so an unverified user can obtain a fresh token instead of being permanently locked out.
  The verify-email UI gets a "resend" action.

### 4. Payment cap

- `PaymentRepository.sumSuccessfulPayments(bookingId, excludePaymentId)` added.
- `PaymentService.create` / `update` compute `remaining = total − sum(SUCCESS excluding this payment)`:
  - reject with 409 when `remaining <= 0` and the write would create/keep a `SUCCESS` payment;
  - clamp a new/updated `SUCCESS` payment amount to `remaining` instead of the full total;
  - leave VNPay IPN paths untouched (they already reconcile against their own attempt amount).
- **Builder call — concurrency:** the cap is enforced under the existing `findByIdForUpdate` booking lock that
  `create`/`update` already take (`lockBooking` / `lockPaymentBooking`), so two concurrent writes cannot both
  read the same remaining balance. No new DB trigger is needed; the guarantee is hard, not best-effort.
- Regression tests: overpay rejected, partial cash payment allowed, repeated success idempotent, concurrent
  writes cannot exceed the total.

### 5. Booking state machine

- Allowed transitions: `PENDING → PAID|CANCELLED`, `PAID → CONFIRMED|CANCELLED`, `CONFIRMED → COMPLETED`,
  `COMPLETED`/`CANCELLED` terminal. Dedicated `confirm`/`complete`/`cancel` endpoints keep their existing
  guards; the generic PUT goes through the same validator.
- Guest count: generic PUT rejects any change to `guestCount` with 409 and a message to cancel and rebook,
  preserving the one-traveler-per-seat invariant. (Alternative considered: accept a full `travelers` list and
  reconcile rows — larger change, deferred.)
- Status changes via generic PUT are restricted to `ROLE_ADMIN`; regular users use the dedicated lifecycle
  endpoints. Controller passes `AuthPrincipal` to the service.

### 6. Refund state machine

- `RefundService.update` validates: `REQUESTED → APPROVED|REJECTED`, `APPROVED → DONE|REJECTED`,
  `REJECTED → REQUESTED` (re-check the reserved-amount cap), `DONE` terminal. Illegal jumps → 409.
- Existing reserved-sum guard stays.

### 7. Supabase RLS and grants (`V12__security_hardening.sql`)

- `ALTER TABLE … ENABLE ROW LEVEL SECURITY` on all app tables exposed in `public`
  (`accounts`, `account_roles`, `bookings`, `travelers`, `payments`, `refunds`, `invoices`,
  `tour_ratings`, `auth_tokens`, `refresh_tokens`, tours/departures/catalog tables).
- `REVOKE ALL ON ALL TABLES IN SCHEMA public FROM anon, authenticated;` and matching
  `ALTER DEFAULT PRIVILEGES` so future tables stay private.
- No permissive policies for `anon`/`authenticated` — default RLS denial is the intended access model.
- Migration is additive; no applied migration is edited. Verification checklist: run the migration in the
  Supabase SQL editor (or via MCP once available) and confirm `anon`/`authenticated` cannot select from
  `bookings` through the Data API while the backend still works.

### 8. Config hardening and cleanup

- `app.swagger.enabled=${SWAGGER_ENABLED:false}`; `OpenApiConfig` and the Swagger `permitAll` matchers are
  conditional. Tests opt in.
- Startup check: when `spring.profiles.active=prod` and `app.auth.cookie-secure=false`, fail fast.
- `RateLimitFilter.bucketFor` gains buckets for `POST /api/bookings`, `POST /api/payments`,
  `POST /api/bookings/*/payments/*`, and `POST /api/payments/vnpay/return` (per-minute/IP, same limiter).
- New `@Scheduled` job deletes `auth_tokens` rows past expiry (alongside the existing 03:00 refresh job).

### 9. Small correctness fixes

- `InvoiceService.voidForBooking(bookingId)` called from booking cancellation; invoice marked `VOID`.
- `TourRatingResponse` no longer exposes `accountId`, `accountUsername`, `bookingId` publicly; admin view keeps
  them via its own DTO if needed.
- `app.booking.max-guests` (default 20) and `app.booking.cutoff-hours` (default 24) enforced in
  `BookingService.create` alongside `startDate > now`.

## Tests

- Backend: unit tests for filter (stale role/status/email, cookie fallback), booking state machine, payment cap,
  refund transitions, rate-limit buckets, token cleanup. DB-free suite must pass locally.
- Frontend: Vitest for session store (no token stored), api client (CSRF header, no Authorization).
- Verification commands: `./mvnw "-Dtest=!*IntegrationTests,!TourApplicationTests" test`,
  `npm run lint`, `npx tsc --noEmit`, `npm test`, `npm run build`.
- Full DB/integration suite and Supabase Data API check are documented but cannot be run here.

## Decisions recorded

- **Human partner:** enforce email verification immediately and add resend-verification (§3).
- **Human partner:** force re-login on deploy; no localStorage compatibility fallback (§2).
- **Builder call:** one CSRF contract — the `AuthResponse.csrfToken` value is what the repository stores and the
  frontend sends; CSRF is required whenever either auth cookie is present, including refresh (§2).
- **Builder call:** payment cap is hard under concurrency via the existing booking `findByIdForUpdate` lock;
  no DB trigger (§4).
- **Builder call:** illegal `guestCount` changes via generic booking PUT are rejected (cancel + rebook) rather
  than reconciled (§5).
- **Final-review fix (2026-12-01), critical — stale access cookie:** a cookie-derived access token that fails
  parse/account-load no longer blocks the chain with a bare 401. The response clears the access cookie
  (`AuthCookieService.clearAccess()`) and the filter continues unauthenticated, so public auth endpoints
  (`POST /api/auth/login`, `/api/auth/refresh`, password recovery, verification) stay reachable for recovery.
  Protected endpoints are then denied by authorization. A Bearer credential keeps the immediate 401. This
  keeps login/refresh usable after secret rotation or an expired cookie while never weakening Bearer handling.
- **Final-review fix (2026-12-01), important — registration + refresh verification:** while
  `app.auth.require-email-verification` is on, `POST /api/auth/register` issues no session (no tokens, no auth
  cookies, `201` with the generic "Email verification sent" success envelope) so sign-up lands on the
  verification flow instead of a usable session. `POST /api/auth/refresh` re-checks `emailVerified` on every
  rotation and revokes all refresh tokens (`403 Email not verified`) for unverified accounts. Changing the
  account email via profile update resets `emailVerified`, revokes all refresh tokens, and reuses the
  verification-token flow, so the prior session cannot survive.
- **Final-review fix (2026-12-01), important — partial-paid cancellation:** generic
  `PUT /api/bookings/{id}` with `status=CANCELLED` is rejected with 409 whenever the booking has any
  `SUCCESS` payment (`PaymentRepository.sumSuccessfulPayments(id) > 0`), even while still `PENDING`; the
  handler must not release seats or promotions. Paid/confirmed bookings use `POST /api/bookings/{id}/refund-request`.
- **Final-review fix (2026-12-01), important — configurable SameSite:** the access/refresh cookie `SameSite` is
  no longer hard-coded to `Lax`; it is driven by `app.auth.cookie-same-site` (env `APP_COOKIE_SAME_SITE`, default
  `Lax`) and passed to both `AuthCookieService` and `HeaderCsrfTokenRepository`. `SameSite=None` fails fast at
  startup unless `app.auth.cookie-secure=true` (in addition to the existing prod `cookie-secure` check), because
  `None` requires a secure context. Cross-site production deployments set `APP_COOKIE_SAME_SITE=None`.

## Manual steps left to the human partner

- Reconnect the browse browser or provide a scoped Supabase token so RLS/grants can be applied and verified.
- Provide/confirm production env values (`APP_COOKIE_SECURE=true`, `SWAGGER_ENABLED=false`, CORS origins).
- Approve this design, then the implementation plan, before code is written.
