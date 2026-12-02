# Quick fixes — result (revised after three review rounds)

> **Review status:** the first implementation was rejected with six explicit objections; a second review rejected the over-broad revalidation scope and the insufficient copy; a final review found stale footer copy and asked for an explicit manual cache check plus a truthful route inventory. This file records the current, corrected work only. Earlier versions falsely claimed that no admin component had been edited and that Swagger was correctly disabled by default; both claims are corrected below.

## Brief plan (actual work performed)

1. **Copy** — replace stale "demo / no real payment / checkout preview" wording with accurate wording that explicitly says *reserve now takes no payment at booking time* and that online payment is a separate VNPay sandbox step.
2. **Invoice** — fix the missing-invoice display bug by adding a real owner-scoped by-booking endpoint (backend) and using it in the view (frontend), with found/missing/error tests.
3. **Swagger** — keep API docs/Swagger UI **enabled by default** (the two new property lines use `${APP_SWAGGER_ENABLED:true}`); production opts out with `APP_SWAGGER_ENABLED=false`.
4. **Revalidation** — wire cache invalidation centrally in `lib/api.ts`, but only for the explicitly listed tour/departure/image/catalogue/rating-moderation mutation paths/methods; the server route validates the bearer token with `GET /api/auth/me` and requires `ROLE_ADMIN`, and the best-effort request is time bounded.
5. **Optional rating privacy** — **SKIPPED** (left unchecked). The exposure remains: `TourRatingResponse` publicly returns `accountId`, `accountUsername` and `bookingId`. Cookie guidance in `.env.example` / `README.md` is informational only and is **not** this step.

Constraints preserved: no git commands, no approval gates, no new dependencies, no shared/production database, no migration edits; `CacheConfig`, `RateLimitFilter`, `pom.xml`, `docker-compose*` and Redis code untouched; `application.properties` received new lines/comments only.

## Progress checklist

- [x] Step 1 — copy wording fixed and verified
- [x] Step 2 — owner-scoped invoice endpoint + view + found/missing/error tests
- [x] Step 3 — Swagger default remains enabled; production opt-out documented; test corrected
- [x] Step 4 — authorized, centrally wired, narrowly scoped and time-bounded revalidation verified
- [ ] Step 5 — optional rating privacy: **skipped intentionally**; exposure identified above
- [x] Final verification run and evidence recorded

## Corrections made to the rejected attempt

| Objection | Correction actually made |
|---|---|
| Unauthenticated `/api/revalidate` | Route now requires a bearer token, calls the backend `GET /api/auth/me`, checks `roleName == "ROLE_ADMIN"`, then calls `revalidateTag(tag, { expire: 0 })`. Nine authorization tests cover admin, missing token, non-admin role, backend 401, unavailable backend (503), backend 500 (502), body-supplied token, arbitrary tags and malformed JSON. |
| Individual admin components edited | **All of my edits were reverted** from `components/admin-tours.tsx` and `components/admin/tour-departures-dialog.tsx` (imports, awaits and the rewritten notice variable). Revalidation is now central in `lib/api.ts`; no admin component is part of this change. |
| Revalidation wiring | `apiRequest` awaits `revalidateAfterMutation(options.token)` centrally, gated by `shouldRevalidateAfterMutation(method, path)` so only the listed tour/departure/image/catalogue/rating-moderation helpers invalidate. Failures are logged with `console.warn` and never fail the mutation. (The second review narrowed this further — see below.) |
| No owner-scoped by-booking invoice endpoint | Added `InvoiceRepository.findOwnedByBooking`, service overload with `AuthPrincipal`, controller principal parameter, `SecurityConfig` authenticated matcher, and repository/service/web tests. Frontend no longer scans the first 100 `/api/invoices/me` records. |
| Swagger default wrongly disabled | New property lines changed to `${APP_SWAGGER_ENABLED:true}`; `OpenApiConfigTest` renamed and updated to expect `true`; docs now state `APP_SWAGGER_ENABLED=false` + `APP_COOKIE_SECURE=true` for production. |
| Step 5 mislabelled / privacy skipped silently | Step 5 is now "optional rating privacy", explicitly unchecked, with the concrete exposure named. |

## Second review corrections

| Objection | Correction actually made |
|---|---|
| `apiRequest` invalidated after **every** authenticated mutation (bookings, payments, profiles, unrelated admin CRUD), causing 403 warnings, checkout delay and unrelated invalidation | Added `lib/revalidation-scope.ts` with an explicit method/path allow-list: `POST/PUT/DELETE /api/admin/tours/{id?}`, `POST/PUT/DELETE /api/tour-departures`, `POST /api/admin/uploads`, `PUT/DELETE /api/admin/ratings/{id}`, and `POST/PUT/DELETE` for the five catalogue resources (destinations, accommodations, vehicles, guides, images). `apiRequest` now calls the invalidation only when `shouldRevalidateAfterMutation(method, path)` is true. No component was edited for this change. |
| No proof that unrelated mutations are excluded | `lib/revalidation-scope.test.ts` (4 tests) lists all included and excluded method/path pairs; `lib/api.test.ts` now asserts that reads, customer booking/payment/profile/auth mutations and unrelated admin account/refund mutations produce **no** `/api/revalidate` call, while a scoped admin mutation awaits it. Earlier assertions that expected an extra revalidation call after `cancelBooking` / account mutations were reverted. |
| Best-effort request could hang | `lib/revalidate-tour-cache.ts` uses `AbortController` + `setTimeout(REVALIDATION_TIMEOUT_MS = 3_000)` (equivalent to `AbortSignal.timeout`), clears the timer in `finally`, logs a warning and resolves on abort/rejection. Tests cover a rejected fetch and a stalled fetch driven past the 3 s timeout; both leave the original mutation successful. |
| Copy did not say "reserve only" takes no payment at booking time | `ONLINE_PAYMENT_NOTICE` now reads: "Reserve now takes no payment at booking time — you pay later. When you choose online payment, it runs through the VNPay sandbox, so no live funds are transferred. Booking and payment records are real." `checkout-copy.test.ts` asserts the reserve/no-payment/pay-later wording explicitly. |

## Step records

### Step 1 — copy

- `lib/checkout-copy.ts` (new) holds the three accurate strings; `lib/checkout-copy.test.ts` was written first and failed on the missing module before implementation.
- Applied in `app/(public)/tours/[id]/page.tsx`, `components/invoice-view.tsx` and `components/site-footer.tsx`. The tour notice now explicitly says **"Reserve now takes no payment at booking time — you pay later"**, then explains that online payment runs through the VNPay sandbox and that booking/payment records are real.
- No component file was edited in the second-review pass; only `lib/checkout-copy.ts` and its test were updated there.
- Verified: focused Vitest 3 passed; grep found no stale strings; full lint/typecheck/build below.

### Step 2 — invoice

**Backend**
- `InvoiceRepository.findOwnedByBooking(bookingId, accountId)` — explicit JPQL with both `i.booking.bookingId = :bookingId` and `i.booking.account.accountId = :accountId`.
- `InvoiceService.getByBooking(bookingId, AuthPrincipal)` — admin/staff keep the broad lookup; a normal user uses the owner-scoped lookup and gets the same 404 when the invoice belongs to someone else. The original one-argument overload remains for internal callers/integration tests.
- `InvoiceController.getByBooking` now passes `@AuthenticationPrincipal AuthPrincipal`.
- `SecurityConfig` has a new `.authenticated()` matcher for `GET /api/invoices/by-booking/{id:[0-9]+}` before the staff allow-list; that path was removed from the staff-only list.
- Tests: `InvoiceRepositoryTest` (JPQL/param contract), `InvoiceServiceTest` (owner hit, foreign invoice → `NoSuchElementException`, admin/staff broad lookup), `SecurityConfigTest` (customer own → 200 with principal asserted, other account → 404, anonymous → 401, admin still 200), `StaffRouteSecurityTest` route updated to allow staff **and** customers.

**Frontend**
- `components/invoice-view.tsx` now calls `getInvoiceByBooking` for both `mine` and `admin` modes — no first-100 scan, no `listMyInvoices` call in this view.
- `lib/invoice-lookup.ts` now exposes `invoiceUiState` / `invoiceNotice`; `lib/invoice-lookup.test.ts` covers found, missing, error precedence and renders missing/error notices through `EmptyState` with `renderToStaticMarkup` to assert visible text and back link.
- A compile error found during verification (`Optional<Invoice>` assigned to `Invoice`) was fixed before the final run.

### Step 3 — Swagger

- `application.properties` (new lines only): `springdoc.api-docs.enabled=${APP_SWAGGER_ENABLED:true}` and `springdoc.swagger-ui.enabled=${APP_SWAGGER_ENABLED:true}`.
- `.env.example` and `tour/README.md` document the production opt-out `APP_SWAGGER_ENABLED=false` together with `APP_COOKIE_SECURE=true`.
- `OpenApiConfigTest` now asserts `true` defaults; it passes. `SecurityConfig` was not changed for this (it keeps its existing permitAll matchers, which now correctly serve docs by default).

### Step 4 — revalidation

- Installed Next 16 docs were read before coding: `updateTag` is Server Action only; a Route Handler needing a fresh next reload uses `revalidateTag(tag, { expire: 0 })`, not `"max"`.
- `app/api/revalidate/route.ts` validates tags first, then requires `Authorization: Bearer …` (or a body `token` supplied by the helper), calls `${API_BASE_URL}/api/auth/me` with `cache: "no-store"`, maps 401/403 → 401/403, network failure → 503, other failures → 502, non-admin role → 403, and only then invalidates `tours` / `tour-{id}` with `{ expire: 0 }`.
- `lib/api-base.ts` shares the backend origin between the API client and the route handler; `lib/api.ts` awaits `revalidateAfterMutation` centrally **only** when `shouldRevalidateAfterMutation(method, path)` matches the explicit allow-list in `lib/revalidation-scope.ts`.
- `lib/revalidation-scope.ts` covers tour create/update/delete, departure create/update/delete, image upload, catalogue (destinations/accommodations/vehicles/guides/images) and rating moderation; it excludes customer booking/payment/profile/auth paths and unrelated admin account/refund/promotion/invoice/bookings paths. `DELETE /api/admin/tours/{id}` was added in the final pass because the backend supports it (see "Route inventory" below).
- `lib/revalidate-tour-cache.ts` forwards the token, awaits the call, bounds it with `AbortController` + 3 s timer, clears the timer in `finally`, and logs best-effort warnings on rejection/timeout/unavailability.
- Tests: route handler 9 cases; `revalidation-scope.test.ts` 4 cases; `revalidate-tour-cache.test.ts` 4 cases (including a stalled request driven past the timeout); `api.test.ts` has three scoped central-wiring cases and asserts no `/api/revalidate` call for unrelated reads/mutations. Four earlier assertions that expected an extra revalidation call after customer/account mutations were reverted.

### Step 5 — optional rating privacy (skipped)

- Not implemented. Current exposure: `tour/src/main/java/com/j2ee/tour/dto/response/TourRatingResponse.java:10-12` publishes `accountId`, `accountUsername` and `bookingId` on the public `GET /api/tours/{id}/ratings` response. Removing or redacting those fields would change the public DTO and existing tests; it was left out of scope as optional.
- The cookie-secure comments added to `.env.example` / `tour/README.md` are informational deployment guidance only; they do not implement this step and no default was changed.

## Final review corrections

- **Footer copy fixed:** `fe-tour/components/site-footer.tsx` no longer says "A demo booking experience." It now reads "© 2026 Hành Trình. Bookings are real; online payments use the VNPay sandbox." `lib/checkout-copy.test.ts` renders the footer with `renderToStaticMarkup` and asserts the old phrase is absent and the new wording visible. Grep confirms no "demo booking experience" string remains in `fe-tour/`. The footer's import of `CHECKOUT_LINK_LABEL` was changed from `@/lib/checkout-copy` to a relative import so the test can resolve it under Vitest (behavior unchanged; Next still compiles it).
- **Scope updated for a real route:** `DELETE /api/admin/tours/{id}` is supported by `AdminTourController` (`@DeleteMapping("/{id}")`), so it was added to `lib/revalidation-scope.ts` and its test. There is **no** frontend `deleteAdminTour` helper, so no UI currently calls it; the scope entry is correct for any future helper and does not invent UI behavior.
- **No dedicated departure cancellation route/helper exists:** `TourDepartureController` exposes only `POST`, `PUT /{id}` and `DELETE /{id}`. Cancellation is performed by `PUT /api/tour-departures/{id}` with status `CANCELLED` (which triggers the backend cascade), already covered by the scope. No `POST .../cancel` route was added. (`StaffRouteSecurityTest` contains test-only route probes, not real controller mappings.)

## Requested three-step manual cache check (to run with a local backend)

1. Open `/admin/tours` while signed in as `ROLE_ADMIN`, edit a tour (e.g. its name or description) and save.
2. Reload the corresponding public tour page `/tours/{id}` (also check `/tours`) — visit it once **before** the edit to warm the `use cache` entries tagged `tours` / `tour-{id}`.
3. Expect the **updated data on that first reload**, with no second reload needed: `revalidateTag(tag, { expire: 0 })` makes the next request a blocking fresh fetch rather than stale-while-revalidate.

Setup caveats:
- Requires the Spring backend running against a **disposable local** PostgreSQL and the frontend running (`npm run dev` or the production build); do not use a shared/production DB.
- The access token must be in browser `localStorage` for an account with `ROLE_ADMIN`; the revalidation route re-checks it via backend `GET /api/auth/me` and rejects everyone else.
- Watch the browser console: if the route is unreachable or the auth check fails, a `console.warn` is emitted and stale data may persist until `cacheLife("minutes")` expires. This check has **not** been executed here (no backend/DB started); it is a manual follow-up, not a passing verification.

## Shared files touched (accurate)

- Step 1: `fe-tour/lib/checkout-copy.ts` (new), `fe-tour/lib/checkout-copy.test.ts` (new), `fe-tour/app/(public)/tours/[id]/page.tsx`, `fe-tour/components/invoice-view.tsx`, `fe-tour/components/site-footer.tsx`.
- Step 2 backend: `tour/src/main/java/com/j2ee/tour/repository/InvoiceRepository.java`, `tour/src/main/java/com/j2ee/tour/service/InvoiceService.java`, `tour/src/main/java/com/j2ee/tour/controller/InvoiceController.java`, `tour/src/main/java/com/j2ee/tour/security/SecurityConfig.java`, `tour/src/test/java/com/j2ee/tour/repository/InvoiceRepositoryTest.java` (new), `tour/src/test/java/com/j2ee/tour/service/InvoiceServiceTest.java` (new), `tour/src/test/java/com/j2ee/tour/security/SecurityConfigTest.java`, `tour/src/test/java/com/j2ee/tour/security/StaffRouteSecurityTest.java`.
- Step 2 frontend: `fe-tour/lib/invoice-lookup.ts`, `fe-tour/lib/invoice-lookup.test.ts`, `fe-tour/components/invoice-view.tsx` (already listed in step 1).
- Step 3: `tour/src/main/resources/application.properties` (two new property lines + comments), `tour/src/test/java/com/j2ee/tour/common/OpenApiConfigTest.java`, `tour/.env.example`, `tour/README.md`.
- Step 4: `fe-tour/app/api/revalidate/route.ts` (new), `fe-tour/app/api/revalidate/route.test.ts` (new), `fe-tour/lib/api-base.ts` (new), `fe-tour/lib/api.ts`, `fe-tour/lib/revalidate-tour-cache.ts` (new/rewritten), `fe-tour/lib/revalidate-tour-cache.test.ts` (new/rewritten), `fe-tour/lib/revalidation-scope.ts` (new), `fe-tour/lib/revalidation-scope.test.ts` (new), `fe-tour/lib/tour-cache.ts` (new), `fe-tour/lib/tour-cache.test.ts` (new), `fe-tour/lib/api.test.ts`.
- Second review only touched `lib/checkout-copy.ts`, `lib/checkout-copy.test.ts`, `lib/revalidation-scope.ts`, `lib/revalidation-scope.test.ts`, `lib/revalidate-tour-cache.ts`, `lib/revalidate-tour-cache.test.ts`, `lib/api.ts` and `lib/api.test.ts`. **No component file was edited in the second-review pass.**
- Final review touched `fe-tour/components/site-footer.tsx` (explicitly requested footer copy fix + relative import), `fe-tour/lib/checkout-copy.test.ts`, `fe-tour/lib/revalidation-scope.ts` and `fe-tour/lib/revalidation-scope.test.ts`.
- Reverted to their prior content for the blocks I had changed: `fe-tour/components/admin-tours.tsx`, `fe-tour/components/admin/tour-departures-dialog.tsx`. **No admin component changes remain in this work.**

## Final verification — actual evidence

| Command (run after all corrections) | Result |
|---|---|
| `npm.cmd test` in `fe-tour/` (after final-review changes) | **46 files / 272 tests passed**, exit 0 |
| `npm.cmd run lint` in `fe-tour/` | exit 0, no output |
| `.\node_modules\.bin\tsc.cmd --noEmit --incremental false` | exit 0 |
| `npm.cmd run build` in `fe-tour/` | compiled successfully, 36 static pages, `/api/revalidate` dynamic (`ƒ`), exit 0 |
| `.\mvnw.cmd "-Dtest=!*IntegrationTests,!TourApplicationTests" test` in `tour/` | **627 tests, 0 failures / 0 errors / 0 skipped — BUILD SUCCESS** (local Java 26.0.1, release 21 target) |
| `.\mvnw.cmd "-Dtest=InvoiceServiceTest,InvoiceRepositoryTest,SecurityConfigTest,StaffRouteSecurityTest,OpenApiConfigTest" test` | **318 tests, 0 failures / 0 errors — BUILD SUCCESS** |

The backend Java files were not changed in the second or final review passes, so the two backend results above are from the unchanged code after the first-review corrections. The final pass re-ran all affected frontend checks: full Vitest (272 tests), ESLint, `tsc --noEmit --incremental false` and `next build` (all exit 0).

No DB-backed class was run; no shared or production database was contacted. No git command, commit or push was issued. No new dependency. No migration edited. `CacheConfig.java`, `RateLimitFilter.java`, `pom.xml`, `docker-compose*` and Redis code untouched.

## Blockers / not verified

- Runtime HTTP checks that `/swagger-ui/**` is 200 by default and 404 with `APP_SWAGGER_ENABLED=false`, and that `/api/revalidate` rejects a real non-admin JWT, need a running backend with a database.
- Live admin→public cache freshness after a tour/departure edit was not measured E2E; the exact three-step manual check with setup caveats is written above. The authorization path, narrowed scope, 3 s abort bound, tag contract and awaited calls are covered by unit tests and the production build.
- `InvoiceRepositoryTest` verifies the JPQL/parameter contract statically (no H2/Testcontainers allowed here); the owner filter is not exercised against a real database.
- Full DB integration suite, SMTP and VNPay sandbox were deliberately out of scope.
- Next.js feedback pass: no qualifying friction candidates retained, so `next internal agent-feedback-instructions` was not run.
