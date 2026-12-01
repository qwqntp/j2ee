# Security Hardening Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close the 28/11 audit's security gaps using live DB-backed authorization in Spring Security, HttpOnly cookie auth with CSRF, enforced service-level state machines/caps, and Supabase RLS as defence in depth.

**Architecture:** Keep the existing custom JWT + opaque refresh-token auth. Make the JWT a bearer of an account id only; Spring Security reloads the current account from PostgreSQL on every request. Move the access token into an HttpOnly cookie and protect state-changing requests with CSRF. Enforce email verification, payment caps and booking/refund transitions in the service layer. Add a Flyway migration that denies Supabase `anon`/`authenticated` access to all app tables and enables RLS.

**Tech Stack:** Java 21, Spring Boot 4.1.1, Spring Security, JJWT 0.13, PostgreSQL + Flyway (Supabase-hosted), Next.js 16 / React 19 / TypeScript strict, Vitest, JUnit 5 + Mockito.

**Spec:** `docs/superpowers/specs/2026-11-30-security-hardening-design.md`

## Global Constraints

- Package-by-layer under `com.j2ee.tour`; constructor injection only; `@Transactional` in `service/`; controllers return `ApiResponse<T>`.
- Statuses are String constants matching SQL `CHECK` constraints; money is `BigDecimal`.
- Never edit applied Flyway migrations `V1`–`V11`; add `V12__security_hardening.sql` and later. `ddl-auto=validate` means entity and schema must change together.
- Never commit or push without explicit permission. End each task at a verified checkpoint, not a commit.
- Bearer-token clients must keep working; no auth-cookie client should be required for scripts/tests.
- Frontend uses npm only, TypeScript strict, `@/*` alias, and the Next 16 rules in `fe-tour/AGENTS.md`; no Next proxy.
- Supabase MCP/CLI are unavailable and browse is offline; `V12` is applied and verified manually by the human partner.
- Backend DB-free test command: `./mvnw "-Dtest=!*IntegrationTests,!TourApplicationTests" test`. Frontend: `npm run lint`, `npx tsc --noEmit`, `npm test`, `npm run build`.

## Review Focus

1. **Old JWT after role downgrade / account disable / password change** — must lose privileges on the next request. Pinned in Task 1 (`CurrentAccountServiceTest`).
2. **Expired access cookie leaves `/api/auth/refresh` unauthenticated by CSRF** — refresh mints a new session and must still require CSRF when the refresh cookie is present. Pinned in Task 2 (`CsrfProtectionTest`).
3. **Two concurrent privileged payment writes** — must not both spend the same remaining balance. Pinned in Task 5 (`PaymentServiceTest` concurrent case).
4. **Existing unverified accounts** — must be able to recover via resend-verification rather than being permanently locked out. Pinned in Task 4 (`AuthServiceTest`, `RateLimitFilterTest`).
5. **Supabase Data API exposure** — `anon`/`authenticated` must not read app tables even after RLS is enabled without policies. Pinned in Task 8 (migration + verification checklist).

---

### Task 1: DB-backed principal

**Files:**
- Modify: `tour/src/main/java/com/j2ee/tour/security/AuthPrincipal.java`
- Create: `tour/src/main/java/com/j2ee/tour/security/CurrentAccountService.java`
- Modify: `tour/src/main/java/com/j2ee/tour/security/JwtAuthenticationFilter.java`
- Test: `tour/src/test/java/com/j2ee/tour/security/CurrentAccountServiceTest.java`, `tour/src/test/java/com/j2ee/tour/security/JwtAuthenticationFilterTest.java`

**Interfaces:**
- Consumes: `JwtService.parse(String) -> AuthPrincipal`, `AccountRepository.findById(Long)`.
- Produces: `CurrentAccountService.load(Long accountId) -> AuthPrincipal` (throws `ApiException(401)` when the account is missing or `status != 1`). `AuthPrincipal` becomes `record AuthPrincipal(Long id, String username, String role, Integer status, Integer emailVerified)` with a 3-arg convenience constructor `this(id, username, role, 1, 1)` so existing call sites/tests keep compiling. Authority list is built from the DB `role`.

- [ ] **Step 1: Write failing tests** in `CurrentAccountServiceTest`: (a) active account returns principal with current role/status/emailVerified; (b) missing account and disabled account (`status=0`) each throw `ApiException` with status 401. In `JwtAuthenticationFilterTest`, add a case where the JWT says `ROLE_ADMIN` but the DB says `ROLE_USER`, asserting the resulting `SecurityContext` authority is `ROLE_USER`.
- [ ] **Step 2: Run the new tests** — `./mvnw "-Dtest=CurrentAccountServiceTest,JwtAuthenticationFilterTest" test` — expected FAIL (class/method missing).
- [ ] **Step 3: Implement** `CurrentAccountService` with constructor injection of `AccountRepository`; in the filter, after `jwtService.parse`, replace the principal with `currentAccountService.load(parsed.id())` and build authorities from that value. Keep the existing 401 JSON response for invalid tokens and add the same for a rejected DB lookup.
- [ ] **Step 4: Run both test classes** — expected PASS; then run the full DB-free suite and record the count.
- [ ] **Step 5: Checkpoint** — verify `git status`, do not commit.

### Task 2: HttpOnly access cookie + CSRF (backend)

**Files:**
- Modify: `tour/src/main/java/com/j2ee/tour/security/AuthCookieService.java`
- Modify: `tour/src/main/java/com/j2ee/tour/dto/response/AuthResponse.java`
- Create: `tour/src/main/java/com/j2ee/tour/security/HeaderCsrfTokenRepository.java`
- Modify: `tour/src/main/java/com/j2ee/tour/controller/AuthController.java`, `tour/src/main/java/com/j2ee/tour/security/SecurityConfig.java`, `tour/src/main/java/com/j2ee/tour/security/JwtAuthenticationFilter.java`

**Interfaces:**
- Consumes: `AuthService.AuthResult` (already carries `accessToken`, `refreshToken`, `account`), Task 1's `AuthPrincipal`.
- Produces: `AuthCookieService.createAccess(String) -> ResponseCookie`, `clearAccess() -> ResponseCookie`, constant `ACCESS_COOKIE_NAME = "access_token"`. `AuthResponse(String accessToken, AccountResponse account, String csrfToken)` — `accessToken` is retained for API compatibility but the frontend stops storing it. `HeaderCsrfTokenRepository implements org.springframework.security.web.csrf.CsrfTokenRepository` with `generateToken`, `saveToken`, `loadToken`; cookie name `XSRF-TOKEN`, header `X-XSRF-TOKEN`, path `/api`, value a random UUID, saved as the same value returned in `AuthResponse.csrfToken`.

- [ ] **Step 1: Write failing tests** in a new `security/CsrfProtectionTest.java`: (a) a POST with the `access_token` cookie and a missing/wrong `X-XSRF-TOKEN` header is 403; (b) a POST with the same cookie and matching header succeeds; (c) a POST with neither auth cookie but a Bearer header succeeds without CSRF; (d) `/api/auth/refresh` with only the refresh cookie and no CSRF header is 403. In `AuthControllerTest`, assert login/refresh responses return a non-blank `csrfToken` and set both cookies.
- [ ] **Step 2: Run the new tests** — expected FAIL.
- [ ] **Step 3: Implement** cookie creation and the token repository; wire it into `SecurityConfig.csrf(...)` with `requireCsrfProtectionMatcher` = unsafe HTTP method AND (`access_token` or `refresh_token` cookie present); make `withCookie()` generate/save a CSRF token, include it in `AuthResponse`, and set the access cookie; make the filter accept the access cookie when no Bearer header is present; rotate the CSRF token on refresh and change-password too.
- [ ] **Step 4: Run the tests** — expected PASS; run the full DB-free suite.
- [ ] **Step 5: Checkpoint** — no commit.

### Task 3: Frontend cookie auth + CSRF

**Files:**
- Modify: `fe-tour/lib/types.ts`, `fe-tour/lib/session.ts`, `fe-tour/lib/api.ts`, `fe-tour/lib/auth.ts`
- Test: `fe-tour/lib/session.test.ts`, `fe-tour/lib/api.test.ts`, `fe-tour/lib/auth.test.ts`

**Interfaces:**
- Consumes: Task 2's `AuthResponse.csrfToken`.
- Produces: `AuthSession` gains `csrfToken: string`; `accessToken` becomes a deprecated always-empty string (33 call sites keep compiling unchanged and send no token). `getCsrfToken(): string | null` exported from `lib/session.ts` reads the browser-only key `tour_csrf_token`. `apiRequest` ignores `options.token` for the `Authorization` header and instead sends `X-XSRF-TOKEN` on POST/PUT/PATCH/DELETE when `getCsrfToken()` is non-null. `ensureSession()` calls `getMe()` without a token.

- [ ] **Step 1: Write failing Vitest cases**: (a) `saveSession` writes no `tour_access_token` key and `accessToken === ""`; (b) `apiRequest` with method POST sends `X-XSRF-TOKEN` and no `Authorization`; (c) `ensureSession` still refreshes once on 401 from `/api/auth/me`.
- [ ] **Step 2: Run** `npm test -- lib/session.test.ts lib/api.test.ts lib/auth.test.ts` — expected FAIL.
- [ ] **Step 3: Implement** the session/api/auth changes. Keep `credentials: "include"`. On force re-login, do not read the old `tour_access_token` key and do not add a Bearer fallback.
- [ ] **Step 4: Run** `npm run lint`, `npx tsc --noEmit`, `npm test` — expected PASS.
- [ ] **Step 5: Checkpoint** — no commit.

### Task 4: Email verification enforcement + resend

**Files:**
- Modify: `tour/src/main/java/com/j2ee/tour/service/AuthService.java`, `tour/src/main/java/com/j2ee/tour/service/BookingService.java`, `tour/src/main/java/com/j2ee/tour/controller/AuthController.java`, `tour/src/main/java/com/j2ee/tour/security/RateLimitFilter.java`, `tour/src/main/resources/application.properties`
- Modify: `fe-tour/lib/api.ts`, `fe-tour/components/verify-email.tsx`
- Test: `service/AuthServiceTest.java`, `service/BookingServiceTest.java`, `security/RateLimitFilterTest.java`, `fe-tour/lib/verify-email.test.ts`

**Interfaces:**
- Consumes: `AuthTokenService.issue(account, type)`, `AfterCommitMailDispatcher`, Task 1's `AuthPrincipal.emailVerified`.
- Produces: property `app.auth.require-email-verification=${REQUIRE_EMAIL_VERIFICATION:true}`; `POST /api/auth/resend-verification` (body `{ email }`, generic 200 response, 5 requests/min/IP bucket `resend-verification`); `resendVerification(email)` in `lib/api.ts`.

- [ ] **Step 1: Write failing tests**: login of an unverified account with the flag on throws 403; booking creation by an unverified account throws 403; resend issues a token and sends mail through the existing dispatcher; resend is rate-limited; frontend resend button calls the new API.
- [ ] **Step 2: Run the new tests** — expected FAIL.
- [ ] **Step 3: Implement** the checks in `login` and `create`, the new endpoint + service method, the rate-limit bucket, and the UI action. Leave Google sign-in unchanged (it already checks `email_verified`).
- [ ] **Step 4: Run backend DB-free suite and frontend checks** — expected PASS.
- [ ] **Step 5: Checkpoint** — no commit.

### Task 5: Payment cap

**Files:**
- Modify: `tour/src/main/java/com/j2ee/tour/repository/PaymentRepository.java`, `tour/src/main/java/com/j2ee/tour/service/PaymentService.java`
- Test: `tour/src/test/java/com/j2ee/tour/service/PaymentServiceTest.java`

**Interfaces:**
- Consumes: existing `findByIdForUpdate`, `sumSuccessfulPayments`, `lockBooking`.
- Produces: `BigDecimal sumSuccessfulPayments(Long bookingId, Long excludePaymentId)` in `PaymentRepository` (JPQL excluding the given payment id; null-safe via `COALESCE`). `PaymentService.create/update` compute `remaining` with that method.

- [ ] **Step 1: Write failing tests**: (a) admin `POST /api/payments` with `SUCCESS` on a fully paid booking is rejected 409; (b) a partial cash payment records exactly `remaining`; (c) updating a payment to `SUCCESS` clamps to `remaining` excluding itself; (d) two concurrent creates on the same booking cannot exceed the total (mock the repository to simulate interleaving and assert the locked read is used).
- [ ] **Step 2: Run** `./mvnw "-Dtest=PaymentServiceTest" test` — expected FAIL.
- [ ] **Step 3: Implement** the cap inside the existing booking lock; leave VNPay IPN paths untouched.
- [ ] **Step 4: Run the test class and the full DB-free suite** — expected PASS.
- [ ] **Step 5: Checkpoint** — no commit.

### Task 6: Booking state machine + guest-count guard

**Files:**
- Create: `tour/src/main/java/com/j2ee/tour/service/BookingStateMachine.java`
- Modify: `tour/src/main/java/com/j2ee/tour/service/BookingService.java`
- Test: `tour/src/test/java/com/j2ee/tour/service/BookingServiceTest.java`, new `tour/src/test/java/com/j2ee/tour/service/BookingStateMachineTest.java`

**Interfaces:**
- Consumes: `BookingUpdateRequest(Long accountId, Integer guestCount, String note, String status)`, Task 1's `AuthPrincipal`.
- Produces: `void BookingStateMachine.assertTransition(String from, String to)` throwing `ApiException(409)` on illegal transitions; allowed set exactly `PENDING→PAID|CANCELLED`, `PAID→CONFIRMED|CANCELLED`, `CONFIRMED→COMPLETED`; `COMPLETED`/`CANCELLED` terminal; same-status is a no-op.

- [ ] **Step 1: Write failing tests**: `CANCELLED→PENDING`, `COMPLETED→PAID`, `PENDING→COMPLETED` all 409; `PAID→CONFIRMED` allowed; generic PUT with a changed `guestCount` is 409 with a "cancel and rebook" message; generic PUT with a status change by a non-admin principal is 403.
- [ ] **Step 2: Run both test classes** — expected FAIL.
- [ ] **Step 3: Implement** the validator and call it from `BookingService.update`; keep the dedicated `confirm`/`complete`/`cancel` guards.
- [ ] **Step 4: Run both classes and the full DB-free suite** — expected PASS.
- [ ] **Step 5: Checkpoint** — no commit.

### Task 7: Refund state machine

**Files:**
- Modify: `tour/src/main/java/com/j2ee/tour/service/RefundService.java`
- Test: Create `tour/src/test/java/com/j2ee/tour/service/RefundServiceTest.java`

**Interfaces:**
- Consumes: existing `sumReservedRefunds`, `request`, `requestRemaining`.
- Produces: allowed transitions enforced in `update`: `REQUESTED→APPROVED|REJECTED`, `APPROVED→DONE|REJECTED`, `REJECTED→REQUESTED` (re-check cap), `DONE` terminal; illegal transitions throw `IllegalStateException` → 409.

- [ ] **Step 1: Write failing tests** for each allowed transition, `DONE→REQUESTED` rejected, and `REJECTED→REQUESTED` re-checking the reserved amount cap.
- [ ] **Step 2: Run** `./mvnw "-Dtest=RefundServiceTest" test` — expected FAIL.
- [ ] **Step 3: Implement** the transition check before mutating the refund; preserve the reserved-amount guard.
- [ ] **Step 4: Run the class and the full DB-free suite** — expected PASS.
- [ ] **Step 5: Checkpoint** — no commit.

### Task 8: Supabase RLS + grants migration

**Files:**
- Create: `tour/src/main/resources/db/migration/V12__security_hardening.sql`
- Create: `j2ee/docs/security/supabase-rls-verification.md` (verification checklist)

**Interfaces:**
- Consumes: table names from `V2__create_schema.sql` plus `tour_ratings` (V6/V10), `refresh_tokens` (V1), `auth_tokens` (V6).
- Produces: one additive migration: `ALTER TABLE … ENABLE ROW LEVEL SECURITY` for every app table in `public`; `REVOKE ALL ON ALL TABLES IN SCHEMA public FROM anon, authenticated`; matching `ALTER DEFAULT PRIVILEGES`; widen the `invoices` status `CHECK` to include `VOID` (needed by Task 10). No permissive policy for `anon`/`authenticated`.

- [ ] **Step 1: Write the migration** with explicit table names (no dynamic DO block) so a reviewer can verify coverage, and a checklist file with the exact SQL Editor verification queries.
- [ ] **Step 2: Review locally** — confirm no `V1`–`V11` file is modified, SQL parses by inspection, and every table in `V2` plus `public.refresh_tokens`, `public.auth_tokens`, `public.tour_ratings` is covered.
- [ ] **Step 3: Hand off** the checklist to the human partner to apply/verify in Supabase (browse offline). Record the result in the checklist file. Do not claim it is applied.
- [ ] **Step 4: Checkpoint** — no commit.

### Task 9: Config hardening and token cleanup

**Files:**
- Modify: `tour/src/main/resources/application.properties`, `tour/src/main/java/com/j2ee/tour/common/OpenApiConfig.java`, `tour/src/main/java/com/j2ee/tour/security/SecurityConfig.java`, `tour/src/main/java/com/j2ee/tour/security/AuthCookieService.java`, `tour/src/main/java/com/j2ee/tour/security/RateLimitFilter.java`
- Create: `tour/src/main/java/com/j2ee/tour/service/AuthTokenCleanupService.java`, `tour/src/test/java/com/j2ee/tour/service/AuthTokenCleanupServiceTest.java`
- Test: `security/RateLimitFilterTest.java`, `security/SecurityConfigTest.java`

**Interfaces:**
- Consumes: `AuthTokenRepository`, `FixedWindowRateLimiter`, existing `RefreshTokenService` schedule.
- Produces: `app.swagger.enabled=${SWAGGER_ENABLED:false}`; `app.auth.cookie-secure` validated at startup when profile is `prod`; rate-limit buckets `bookings`, `payments`, `vnpay` (10/min/IP) and `vnpay-return` (30/min/IP); `AuthTokenCleanupService.cleanupExpired()` scheduled at `0 5 3 * * *`, deleting `auth_tokens` with `expiresAt < now`.

- [ ] **Step 1: Write failing tests**: new bucket paths return 429 on the 11th request; expired auth tokens are deleted while unexpired ones remain; Swagger paths are not permitAll when the flag is false.
- [ ] **Step 2: Run the tests** — expected FAIL.
- [ ] **Step 3: Implement** the property gates, startup check, buckets, and cleanup job (new repository method `deleteExpired(LocalDateTime now)`).
- [ ] **Step 4: Run the full DB-free suite** — expected PASS.
- [ ] **Step 5: Checkpoint** — no commit.

### Task 10: Small correctness fixes

**Files:**
- Modify: `tour/src/main/java/com/j2ee/tour/service/InvoiceService.java`, `tour/src/main/java/com/j2ee/tour/service/BookingService.java`, `tour/src/main/java/com/j2ee/tour/dto/response/TourRatingResponse.java`, `tour/src/main/java/com/j2ee/tour/dto/request/CreateBookingRequest.java`, `tour/src/main/resources/application.properties`
- Test: `service/BookingServiceTest.java`, `controller/TourRatingControllerTest.java`, new `service/InvoiceServiceTest.java`

**Interfaces:**
- Consumes: Task 8's widened invoice `CHECK`; `InvoiceRepository.findByBookingBookingId`.
- Produces: `InvoiceService.voidForBooking(Long bookingId)` (sets the single invoice to `VOID`, no-op when absent); `app.booking.max-guests=${BOOKING_MAX_GUESTS:20}`, `app.booking.cutoff-hours=${BOOKING_CUTOFF_HOURS:24}`; public `TourRatingResponse` fields reduced to `id`, `tourId`, `rating`, `comment`, `status`, `createdAt`.

- [ ] **Step 1: Write failing tests**: cancelling a paid booking voids its invoice; bookings more than 24h out are accepted and within 24h rejected; `guestCount=21` rejected; public rating JSON has no account or booking identifiers.
- [ ] **Step 2: Run the tests** — expected FAIL.
- [ ] **Step 3: Implement** the fixes; ensure the admin rating screen still gets owner details through its own DTO if it currently relies on `TourRatingResponse`.
- [ ] **Step 4: Run backend DB-free suite and frontend checks** — expected PASS.
- [ ] **Step 5: Final checkpoint** — no commit; update `docs/progress.md` with what changed and what still needs real-environment verification.
