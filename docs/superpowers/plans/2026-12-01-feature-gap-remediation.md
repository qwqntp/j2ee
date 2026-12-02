# Feature Gap Remediation Implementation Plan

> REQUIRED SUB-SKILL for agents: use subagent-driven-development or executing-plans. Steps use checkbox syntax.

Goal: Close every confirmed finding from the 2026-12-01 verification of the 2026-11-28 feature audit, preserving the merged Redis cache work and security-hardening work.

Architecture: Backend adds customer-scoped reads, stronger auth checks, audit records, real reports, and server-side cache invalidation. Frontend adds missing customer states, admin workflows, filters, and accurate copy. V12 must be applied before any later migration.

Tech Stack: Java 21, Spring Boot 4.1.1, PostgreSQL/Flyway, Redis, Next.js 16, TypeScript, Vitest.

Authority: docs/feature-audit-2026-11-28.md plus the verified findings from this session. Corrected scope is recorded where a finding was partly stale.

Status: Draft. No implementation, commit, or push authorized by this document.

## Overview description of the problems

The audit found four groups of gaps that still matter after the current merge.

1. Customer visibility and truthfulness. Customers can request refunds but cannot see status. An unpaid booking can render a placeholder invoice. Checkout and invoice copy still call the live booking flow a demo. The order list sends no filters and has no status tabs. Public ratings show only the first five reviews.

2. Admin completeness. Public Next.js cache tags are never revalidated after admin edits, so stale pages can outlive backend cache eviction. There is no admin flow to create a booking for a customer, no audit trail, no recent-booking or failed-payment dashboard panels, no Excel or per-tour report, no rating filters/pagination, no related-record selectors in the tour form, no invoice search by booking code, and the instant-navigation warning remains unverified.

3. Security and production readiness. Password changes revoke refresh tokens but leave access tokens valid for up to 15 minutes. Email verification is enforced for booking creation but not globally. Auth rate limits stay in memory. Swagger is not publicly permitted when disabled, but endpoints are not explicitly disabled. The legacy signed payment callback remains admin-only, so a PSP cannot call it. V12 is written but not applied or live-verified. Full database, SMTP, VNPay sandbox, browser E2E, and accessibility checks remain unverified.

4. Merge interaction. The Redis branch removed the cache-eviction annotation from BookingService; the security branch added Value-backed limits. The only conflict was the import block. Resolution: keep org.springframework.beans.factory.annotation.Value, drop org.springframework.cache.annotation.CacheEvict. The file is staged. Fresh compile after resolution: BUILD SUCCESS, 221 sources.

## Global Constraints

- Work on branch phat with the merge of feature/redis in progress. Do not commit or push without explicit permission.
- Keep Java 21, Spring Boot 4.1.1, Next.js 16, existing Redis and PostgreSQL connections. No new dependency without dependency review and explicit approval.
- Flyway V1 to V11 are applied. V12 is written but not applied. Apply and verify V12 before adding V13. Never edit an applied migration.
- Preserve public JSON shapes, role checks, owner scope, booking locks, VNPay signature checks, and PostgreSQL seat authority.
- Never use shared Supabase data for destructive tests. Use a dedicated disposable database or get explicit current-database authorization for each run.
- No broad Redis clears. Use isolated key prefixes and SCAN for test cleanup.
- Existing comments stay unless their statement becomes false; update rather than delete silently.
- Add one focused assertion test per behavior change. No skipped new tests and no suppressed checks.

## Review Focus

1. Warm or unauthenticated views must not expose another account refunds, invoices, or bookings.
2. Cache revalidation must not depend on client-side refresh; server cache tags must be invalidated after successful admin writes.
3. JWT changes must not lock out valid sessions or leave stale tokens after password or email changes.
4. V12 and any later migration must be additive, ownership-safe, and verified before later migrations depend on them.
5. New PSP callback paths must reject forged, replayed, or mismatched amounts without breaking VNPay IPN idempotency.

## File structure and ownership

| Area | Files | Responsibility |
| --- | --- | --- |
| Customer refunds | RefundController, RefundService, RefundRepository, SecurityConfig, lib/api.ts, trip-detail.tsx | Customer-scoped refund read and status display |
| Invoices | InvoiceService, InvoiceRepository, InvoiceController, SecurityConfig, invoice-view.tsx | Ownership-checked invoice lookup and no placeholder render |
| Catalogue reads | lib/tours.ts, new /api/admin/revalidate route handler, admin-tours, tour-departures-dialog, admin-catalog | Same-origin route-handler tag revalidation after browser mutations |
| Admin workflow | BookingService, CreateBookingRequest, SecurityConfig, admin-bookings.tsx | Admin booking creation for a selected customer |
| Audit | new V13, new entity/service/controller, app/admin/audit/page.tsx | Sensitive-change log and read-only admin view |
| Dashboard and reports | AdminStatsService, AdminReportController, RevenueReportService, admin-dashboard.tsx | Panels, filters, Excel and per-tour reports |
| Ratings | TourRatingService, TourRatingController, admin-ratings.tsx, tour-ratings.tsx | Filters, pagination, public page controls |
| Auth and session | AuthService, JwtService, JwtAuthenticationFilter, CurrentAccountService, SecurityConfig, application.properties | Token versions and global verification checks |
| Rate limit | FixedWindowRateLimiter, RateLimitFilter | Redis-backed shared counters |
| Payment callback | PaymentController, PaymentService, PaymentSignatureService, SecurityConfig | Public signed PSP callback |
| Migrations and verification | V12__security_hardening.sql, docs/security/supabase-rls-verification.md | Apply and record live evidence |

### Task 1: Customer refund status

Files: RefundController, RefundService, RefundRepository, SecurityConfig, lib/api.ts, trip-detail.tsx, new focused tests.

Interfaces:
- Produces GET /api/refunds/me returning refunds owned by the authenticated account: id, bookingId, amount, status, requestedAt, processedAt.
- Consumes existing RefundResponse and payment/booking ownership relations.
- Frontend: getMyRefunds(token, bookingId?) returning Refund array.

- [ ] Step 1: Write failing tests. Service test rejects cross-account reads; controller test returns 401 without token and 200 with owner token; component test renders status and processedAt.
- [ ] Step 2: Run named tests and confirm failure.
- [ ] Step 3: Add repository query through payment to booking to account; add authenticated route before the existing admin refund matcher; render status in trip-detail after a refund request.
- [ ] Step 4: Re-run selected tests and git diff --check. No shared-DB write.

### Task 2: Invoice not-found placeholder

Files: InvoiceService, InvoiceRepository, InvoiceController, SecurityConfig, invoice-view.tsx, tests.

Interfaces:
- Produces GET /api/invoices/me/by-booking/{bookingId}, authenticated and owner-scoped; 404 when absent.
- Frontend uses direct lookup instead of scanning 100 invoices.

- [ ] Step 1: Write tests for owner hit, other-account 404, and frontend empty state.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Implement repository, service, controller; replace the first-100 lookup.
- [ ] Step 4: Verify tests and confirm the placeholder fallback is gone.

### Task 3: Accurate payment copy

Files: app/(public)/tours/[id]/page.tsx line 325, components/invoice-view.tsx line 258, components/site-footer.tsx line 50.

- [ ] Step 1: Write a static assertion that the three old phrases are absent.
- [ ] Step 2: Verify it fails.
- [ ] Step 3: Replace with sandbox-accurate copy: VNPay sandbox handles card details; no real money moves; footer link label Checkout.
- [ ] Step 4: Run npm test, tsc --noEmit, npm run lint.

### Task 4: Customer booking filters and status tabs

Files: components/account-bookings.tsx, lib/api.ts, lib/booking-list.test.ts.

- [ ] Step 1: Add tests for status-to-filter mapping and tab state.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Replace the empty filter object at line 50 with the selected status filter; add All, Pending, Paid, Confirmed, Completed, Cancelled tabs; keep page state in sync.
- [ ] Step 4: Run frontend checks.

### Task 5: Public ratings pagination

Files: components/tour-ratings.tsx, lib/api.ts, tests.

- [ ] Step 1: Test that page 1 calls getTourRatings with page 1; test disabled previous button on page 0.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Add page state and controls; keep average and count from the current response.
- [ ] Step 4: Run frontend checks.

### Task 6: Admin edit cache revalidation

Files: lib/tours.ts, new same-origin route handler under app/api/admin/revalidate, admin-tours.tsx, components/admin/tour-departures-dialog.tsx, admin-catalog.tsx. No backend service edits: TourCacheInvalidator is already staged in TourService and the five related-content services.

Interfaces:
- The access_token cookie is scoped to /api, so browser mutations stay in apiRequest and a same-origin /api/admin/revalidate route handler calls revalidateTag after backend success. The handler checks ROLE_ADMIN through /api/auth/me before revalidating.
- Revalidate tag tours and the specific tour tag only after a successful backend response; never on failure.
- Cover tour edits, departure edits in tour-departures-dialog, and destination edits in admin-catalog, all of which feed cached tours.ts reads.

- [ ] Step 1: Write tests proving the route handler rejects non-admin callers and revalidates only after backend success, not on failure.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Add the /api/admin/revalidate handler and invoke it from the three real editors after successful apiRequest calls.
- [ ] Step 4: Verify in a browser that an edited tour title, departure, and destination appear on /tours without waiting for TTL.

### Task 7: Admin creates booking for customer

Files: CreateBookingRequest, BookingService, SecurityConfig, admin-bookings.tsx, tests.

- [ ] Step 1: Test non-admin cannot pass accountId; admin can and the booking belongs to that account.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Add optional accountId accepted only for ROLE_ADMIN; build traveler rows from admin input. Populate the selector from accounts or from customers whose accountId is non-null, and send accountId explicitly, never Customer.customerId.
- [ ] Step 4: Verify selected tests; do not alter owner-scoped read paths.

### Task 8: Audit log

Files: new V13__audit_log.sql after V12 is applied and verified, new AuditLog entity, repository, service, controller, app/admin/audit/page.tsx, tests. Reserve V13 exclusively for this task.

- [ ] Step 1: Decide allowlist: tour/departure changes, account role/status changes, payment status changes, refund moderation, invoice VOID.
- [ ] Step 2: Write repository, service, controller tests for append-only records and admin-only reads.
- [ ] Step 3: Add Flyway V13 and call the service from allowlisted mutations after success.
- [ ] Step 4: Verify migration on a disposable database with Flyway enabled.

### Task 9: Dashboard panels and date filtering

Files: AdminStatsService, AdminStats DTO, stats controller, admin-dashboard.tsx, tests.

- [ ] Step 1: Test that a date window scopes recent bookings, failed payments, and existing aggregates.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Add recentBookings and failedPayments to stats; add 7, 30, 90-day presets alongside from and to; render two panels.
- [ ] Step 4: Verify selected tests and frontend checks.

### Task 10: Excel and per-tour reports

Files: AdminReportController, RevenueReportService, lib/api.ts, admin-dashboard.tsx, tests.

- [ ] Step 1: Decide export format. Prefer an approved existing dependency. Otherwise record that CSV with UTF-8 BOM remains the Excel-compatible fallback.
- [ ] Step 2: Test revenue-by-tour totals and date boundaries.
- [ ] Step 3: Add per-tour endpoint and UI export; add Excel export only after dependency review.
- [ ] Step 4: Verify selected tests; report any deferred dependency decision explicitly.

### Task 11: Admin ratings filter and pagination

Files: TourRatingService, TourRatingController, TourRatingRepository, admin-ratings.tsx, tests.

- [ ] Step 1: Test status and tour filters plus page size.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Replace listAdminRatings with 0 and 100 with paged filtered calls and add controls.
- [ ] Step 4: Verify tests and frontend checks.

### Task 12: Tour form related-record selectors

Files: admin-tours.tsx, related list APIs, tests.

- [ ] Step 1: Test that selecting accommodation, guide, promotion, destinations, vehicles produces correct TourInput IDs.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Replace carried-forward hidden IDs with real selectors populated from existing admin list endpoints.
- [ ] Step 4: Verify tests.

### Task 13: Invoice search by booking code

Files: InvoiceController, InvoiceService, InvoiceRepository, AdminInvoiceListItem, admin-invoices.tsx, tests.

- [ ] Step 1: Test that q matches booking code case-insensitively and does not expose customer PII to non-staff.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Add booking-code predicate to findAdminPage; add bookingCode to AdminInvoiceListItem and render it in the admin table so a match is visible.
- [ ] Step 4: Verify tests.

### Task 14: Instant-navigation warning

Files: admin-gate.tsx, app/admin/layout.tsx, browser evidence.

- [ ] Step 1: Reproduce with npm run build and browser console; record whether the warning appears.
- [ ] Step 2: If absent, record not reproduced with command output; do not change code.
- [ ] Step 3: If present, stabilize the gate fallback height/loading state and re-run.
- [ ] Step 4: Save evidence in docs/admin/task-next-instant-fix-result.md.

### Task 15: Invalidate access tokens after password change/reset

Files: new V14__token_version.sql after V13, Account, security/JwtService, JwtAuthenticationFilter, CurrentAccountService, AuthService, GoogleAuthService, AccountService, tests. Reserve V14 exclusively for this task.

- [ ] Step 1: Test old Bearer token fails after password change/reset while the new token works; test Google sign-in after a password reset and admin password/role change.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Add tokenVersion to Account and JWT claims; pass it in every JwtService.issue call including GoogleAuthService; increment it on AuthService password change/reset, GoogleAuthService.linkExistingAccount password overwrite, and AccountService update when password or role changes; load it in CurrentAccountService and reject mismatches.
- [ ] Step 4: Verify V14 on a disposable DB and selected auth/account tests.

### Task 16: Global email-verification enforcement

Files: JwtAuthenticationFilter, CurrentAccountService, SecurityConfig, application.properties, tests.

- [ ] Step 1: Test the guard only when app.auth.require-email-verification=true, exempt ROLE_ADMIN, and allow /api/auth/me, /api/profile, /api/auth/logout, /api/auth/verify-email, and /api/auth/resend-verification.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Enforce emailVerified from the authenticated principal under that flag and allowlist; do not trap users who reset their email to unverified in ProfileService.
- [ ] Step 4: Verify auth, profile, and booking tests; keep the BookingService explicit check.

### Task 17: Shared rate limits

Files: FixedWindowRateLimiter, RateLimitFilter, configuration, tests.

- [x] Step 1: Record decision: this reverses the earlier single-instance in-memory decision. Get explicit approval before implementation. Human-partner approval recorded for Redis as the shared rate-limit backend (in-memory fallback retained); live shared-counter evidence from a disposable Redis container is in `docs/security/production-verification-2026-12-02.md` (Task 5 section).
- [ ] Step 2: Test atomic counter increment and independent limits per IP/bucket.
- [ ] Step 3: Keep the Clock-only constructor and fall back to the in-memory window when Redis is absent or fails; if Redis is injected, make it optional and use an atomic script under an isolated test prefix. Preserve acquire signature and fail-open behavior so existing unit tests and SPRING_CACHE_TYPE=none runs still start.
- [ ] Step 4: Verify selected tests with a disposable Redis namespace.

### Task 18: Fully disable Swagger when configured off

Files: application.properties, OpenApiConfig, SecurityConfig, tests.

- [ ] Step 1: Test SWAGGER_ENABLED=false makes /v3/api-docs and /swagger-ui unavailable even to authenticated users.
- [ ] Step 2: Verify failure.
- [ ] Step 3: Set springdoc api-docs and swagger-ui enabled flags from the same property; keep permitAll only when enabled.
- [ ] Step 4: Verify tests and document exact property names.

### Task 19: Public signed PSP callback

Files: PaymentController, new public callback handler or dedicated controller, PaymentService, PaymentSignatureService, SecurityConfig, tests.

- [ ] Step 1: First decide whether a second public webhook is needed alongside VNPay IPN. Test valid signature applied, invalid signature rejected, duplicate callback idempotent, amount mismatch rejected, and unauthenticated principal does not throw.
- [ ] Step 2: Verify failure.
- [ ] Step 3: If needed, add a public HMAC-signed route with its own handler that verifies the signature and locks the booking without PaymentService.ensureOwned. Do not pass a null AuthPrincipal into handleCallback. Keep the legacy authenticated route where existing callers or tests depend on it, or remove it explicitly with those tests updated. Keep VNPay IPN unchanged.
- [ ] Step 4: Verify payment and security tests.

### Task 20: Apply and verify V12

Files: docs/security/supabase-rls-verification.md, V12__security_hardening.sql.

- [x] Step 1: Run the A0 ownership preflight. — A0 PASS, 22 tables all `can_alter = t`, owner/migration role `postgres` (`docs/security/production-verification-2026-12-02.md`, Applied → A0 ownership / ALTER-privilege preflight, 2026-12-02T06:26:42Z).
- [ ] Step 2: If any table cannot be altered, stop and report; do not edit V12.
- [x] Step 3: Apply V12 through Flyway or the SQL editor and record the Flyway row. — V12, V13 and V14 applied by Flyway on Spring Boot startup; rows `12|security hardening|t`, `13|audit log|t`, `14|token version|t`, zero failed rows (`docs/security/production-verification-2026-12-02.md`, Applied → Step 1 and Step 2, 2026-12-02T06:32:35Z).
- [x] Step 4: Verify all 22 tables have RLS enabled and there are no SELECT grants for `anon`/`authenticated`. — RLS count 23 (22 app tables + `flyway_schema_history`); SELECT-only grant query for `anon`/`authenticated` returned no rows (`docs/security/production-verification-2026-12-02.md`, Verified → Task 3 / Step 1 and Step 2a, 2026-12-02T07:00:07Z/07:00:08Z).

### Task 21: Runtime verification evidence

Files: docs/progress.md and dedicated test reports.

- [ ] Step 1: Run PostgreSQL integration with a dedicated database or explicit current-database authorization. **Blocked:** no authorisation to run the integration suite against production; needs a dedicated test database (`docs/security/production-verification-2026-12-02.md` → Blocked).
- [ ] Step 2: Run SMTP and VNPay sandbox checks with isolated credentials. **Blocked:** no safe SMTP recipient/authorisation and no VNPay sandbox credentials; both checks would create real external side effects (`docs/security/production-verification-2026-12-02.md` → Blocked).
- [ ] Step 3: Run browser E2E on desktop/mobile and accessibility checks; include instant navigation. **Blocked:** authenticated write flows and admin routes were out of the read-only scope; only public pages were checked and instant navigation was NOT REPRODUCED (`docs/security/production-verification-2026-12-02.md` → Task 6 / Step 1 and Step 3).
- [ ] Step 4: Record exact commands, pass/fail counts, and unresolved warnings. Never call an unrun check passing.

## Verification commands

- Backend safe unit: cd tour then run mvnw with -Dtest excluding IntegrationTests and TourApplicationTests.
- Backend integration: use a dedicated disposable database; do not run bare mvn test against shared defaults.
- Frontend: npm test, tsc --noEmit, npm run lint, npm run build.
- Global: git diff --check and inspect git status. No commits or pushes.

## Self-review and handoff

- [x] Each finding maps to a task.
- [x] Corrected scope recorded for partly stale findings.
- [x] Merge conflict resolution recorded; compile was BUILD SUCCESS after resolution.
- [x] External review findings verified against source and incorporated: route-handler cookie path and real editors, public callback principal bug, tokenVersion callers, email-verification flag/allowlist, Customer versus Account ID, explicit V13/V14 numbers, AdminInvoiceListItem bookingCode, and rate-limiter test fallback.
- [ ] User approval required before implementation.
