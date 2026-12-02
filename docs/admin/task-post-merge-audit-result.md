# Post-merge workspace audit

Date: 2026-12-02

## Scope and evidence

This is a static inspection of the current workspace, not a verification of a Git revision or of a deployed system. Historical reports were used only to identify requirements and leads. No Git commands, application/test processes, database connections, payment-provider calls, environment-file reads, or secret inspection were performed. No tests were run; existing test files are evidence of intended coverage, not passing results. References below are relative to the workspace root. **Confirmed by source** means the described control flow is present, not that a live exploit or concurrent interleaving was executed.

This review covers the central paths in each requested area, but does not establish exhaustive coverage of every endpoint, frontend interaction, migration upgrade history, deployment topology, or query plan. Those gaps are listed under runtime verification. Severity describes impact under the stated conditions.

## Actual bugs

### PM-01 — High — Signed callbacks understate money received after a partial payment

**Evidence:** `tour/src/main/java/com/j2ee/tour/service/PaymentService.java:106-139`, `applyCallback`, validates the signed callback amount against the **full** booking total but stores only `requireOutstandingBalance`; `:278-287` computes that balance. The callback is exposed without a session at `controller/PspPaymentCallbackController.java` and gated by signature in `PaymentService.handlePublicCallback:99-103`.

**Reproduction:** A booking totals 100, an earlier successful payment records 30, and a valid signed callback states that the provider collected 100. The new payment records 70, although the provider reported 100.

**Impact:** Actual receipts exceed the recorded ledger by 30; refunds, invoices and revenue derived from the ledger cannot account for the overpayment.

**Minimal fix:** Record the actual verified provider amount, identify the excess explicitly, and route it into an auditable overpayment/refund reconciliation workflow. Do not silently cap a provider-reported amount; agree the callback contract with the provider.

**Tests:** Partial success followed by full callback; duplicate callback; fully paid booking followed by a distinct valid callback; rollback and concurrent delivery. **Status:** confirmed by source; provider contract and actual money movement require runtime verification.

### PM-02 — High — Late signed callback can create an unrefunded payment on a cancelled booking

**Evidence:** `PaymentService.handlePublicCallback:99-103` and `applyCallback:106-139` do not call `rejectCancelledSuccess`; that guard exists for manual create/update at `:202-205,227-230,340-345`. `recomputeBookingStatus:301-305` simply returns for a cancelled booking.

**Reproduction:** Cancel an unpaid booking, then deliver a correctly signed, previously initiated non-managed PSP success callback for its full amount.

**Impact:** A successful payment is persisted for a cancelled booking without a corresponding refund reservation; customer money needs manual discovery and reconciliation.

**Minimal fix:** Persist verified late receipts as actual financial events and atomically create a review/refund obligation rather than rejecting or silently treating them as normal settlement. Coordinate with PM-01.

**Tests:** Signed late success after user cancellation, expiry and departure cancellation; duplicate deliveries; refund creation and concurrency. **Status:** confirmed by source; live provider behavior unverified.

### PM-03 — High — Verified late VNPay success has no durable resolution

**Evidence:** `VnpayPaymentService.applyVerified:162-187` returns `UNRESOLVED` when the departure is cancelled, booking is not pending, or remaining balance differs; it leaves the payment `PENDING`. `controller/VnpayPaymentController.java:80-105` returns code 99. `TourDepartureService.cascadeCancel:107-126` cancels bookings but refunds only already-successful payments.

**Reproduction:** A VNPay payment is accepted by the provider while departure cancellation wins the booking lock before the success IPN/QueryDr result is applied.

**Impact:** A genuine charge is neither represented as successful nor automatically reserved for refund; repeated reconciliation remains unresolved. The current refusal to mark the cancelled booking paid avoids another inconsistency but does not account for the money.

**Minimal fix:** Under the booking lock, durably record the verified settlement and create an idempotent late-payment exception/refund obligation without reactivating the booking; expose an operator recovery path.

**Tests:** Cancellation versus IPN and QueryDr races, duplicate successes, mismatch with another payment, refund reservation exactly once. **Status:** confirmed by source; race and provider delivery require runtime verification.

### PM-04 — High — Departure cancellation reverses the booking/departure lock order

**Evidence:** `TourDepartureService.update:89-96` locks departure then `cascadeCancel:107-110` locks bookings. `BookingService.cancelPendingBooking:408-415`, `requestRefund:424-449`, and `update:237-257` first lock the booking and then lock the departure.

**Reproduction:** Concurrently cancel a departure and cancel/update/refund one of its bookings: each transaction can hold a row the other needs.

**Impact:** Database deadlock aborts one transaction, producing failed operations and possible repeated retry failures under load. PostgreSQL resolves deadlocks; this is not proof of permanent corruption.

**Minimal fix:** Establish and enforce a single lock order across all affected operations, including expiry and payment; make retry of transient deadlock failures safe.

**Tests:** Two-transaction PostgreSQL integration tests with barriers for departure cancel versus booking cancel, update, refund and expiry. **Status:** conflicting source lock order confirmed; actual deadlock requires runtime verification.

### PM-05 — High — Partially paid pending bookings cannot be cancelled through the suggested refund route

**Evidence:** `BookingService.cancel:372-385` rejects any successful payment; `update:263-270` says to use the refund-request endpoint; `requestRefund:424-430` accepts only `PAID` or `CONFIRMED`; `expirePending:392-403` also skips any successful payment.

**Reproduction:** A pending booking has a successful payment below its total. Call cancel, generic cancellation, or refund-request.

**Impact:** The customer cannot cancel and recover the partial payment through these flows; seats and promotion usage stay reserved indefinitely unless an operator intervenes.

**Minimal fix:** Permit the refund cancellation flow for a pending booking with successful payments, retaining locks and refund caps; make the error message match supported behavior.

**Tests:** Partial payment → refund cancellation, duplicate request, no-payment cancellation, concurrent payment, seat/promotion restoration. **Status:** confirmed by source. Whether current UI exposes partial-payment creation is not established; existing/legacy records and provider integrations remain relevant.

### PM-06 — High — Admin can change booked slots independently of reservations

**Evidence:** `TourDepartureService.update:89-94` calls `apply`, which at `:149-155,174-181` accepts `request.bookedSlots()` instead of the current count; `dto/request/TourDepartureRequest.java:12-20` accepts any nonnegative count up to capacity.

**Reproduction:** An administrator sends a direct departure update with bookedSlots lower than existing active reservations, then customers reserve the apparently free seats.

**Impact:** The counter and actual reservations diverge; the capacity check can admit more guests than the departure can carry.

**Minimal fix:** Disallow externally changing booked slots on existing departures; derive or reconcile the counter using locked booking operations. Restrict any exceptional correction to a separately audited operation with invariant checks.

**Tests:** Direct API attempts to lower/increase bookedSlots with active bookings; concurrent booking/update; capacity and cancellation invariants. **Status:** confirmed by source.

### PM-07 — High — Administrator password reset does not revoke existing refresh sessions

**Evidence:** `AccountService.update:100-115` changes the password and increments token version, but does not revoke refresh tokens. `RefreshTokenService.rotate:54-75` checks token validity and account status, then issues a new token; `AuthService.refresh:135-145` issues a current-version access token. In contrast, `AuthService.resetPassword:184-192` explicitly revokes all refresh tokens.

**Reproduction:** Obtain a refresh token, have an administrator change that account's password, then rotate the old refresh token.

**Impact:** A session that an administrator intended to terminate can regain access despite access-token version invalidation.

**Minimal fix:** Revoke all refresh tokens transactionally when an administrator changes a password; define and test policy for role changes and disable/re-enable as well.

**Tests:** Old access and refresh rejected after admin password change; fresh login succeeds; concurrent rotation/reset. **Status:** confirmed by source; race behavior requires runtime verification.

### PM-08 — High — Same guest count in generic booking update can reprice a reservation

**Evidence:** `BookingService.update:243-248` only rejects a *different* guest count, but `:274-291,307-315` recalculates price/discount whenever guestCount is supplied. The owner may use this endpoint (`:238-242`); `dto/request/BookingUpdateRequest.java` defines the request.

**Reproduction:** Book at one departure price, have the departure price changed, then send a PUT with the original guest count, including on a paid booking.

**Impact:** Agreed total can change without changing travelers; successful payments and existing invoice may no longer match the booking. A lower current price may also change what the customer owes.

**Minimal fix:** Treat unchanged guest count as a no-op and retain the booking's price snapshot; prohibit repricing financial fields after creation except through a controlled adjustment flow.

**Tests:** Same-count PUT before and after payment, with changed departure price/promotion; verify total, payment and invoice remain unchanged. **Status:** confirmed by source.

### PM-09 — High — Refund ledger can be erased and payment status rewritten

**Evidence:** `RefundCrudController.delete:45-48` delegates to `RefundService.delete:152-155` without status restriction. Refund caps sum reserved statuses (`RefundService:23,68-75,93-113`). `PaymentService.update:221-255` allows a successful non-managed payment to change status without checking refunds; delete checks refunds only at `:261-269`.

**Reproduction:** Admin deletes a DONE refund and requests another refund, or changes a successful payment with an existing refund to FAILED.

**Impact:** Refund history and cap accounting can be lost, permitting duplicate refund reservations or reports inconsistent with actual money movement.

**Minimal fix:** Make settled financial records immutable; disallow deletion of processed refunds and payment status changes when refund records exist, using explicit reversal/adjustment records where necessary.

**Tests:** Delete DONE/APPROVED refund, update refunded payment, repeat reservation, concurrent refund/update. **Status:** confirmed by source; actual provider refund execution is outside the inspected flow.

### PM-10 — Medium — Invoice stays unpaid after manual settlement; generic invoice CRUD can contradict booking

**Evidence:** `PaymentService.recomputeBookingStatus:301-316` calls the no-method `InvoiceService.createForPaidBooking` for manual/legacy settlement. `InvoiceService.createForPaidBooking:105-123` upgrades an existing `UNPAID` invoice only when `settlementMethod != null`. Its generic `create/update/apply:183-217`, exposed by `InvoiceController:69-85`, also accepts requested status and amounts independently of the booking.

**Reproduction:** Create an UNPAID invoice for a pending booking and settle it with manual cash; alternatively update invoice status/amount through admin API.

**Impact:** Paid bookings can display an unpaid or financially inconsistent invoice.

**Minimal fix:** Centralize invoice transitions on payment/booking state, always update a pre-existing unpaid invoice upon settlement, and validate administrative invoice edits against authoritative amounts/state.

**Tests:** Pre-existing UNPAID invoice → cash, callback and VNPay settlement; invalid invoice updates; cancellation/void. **Status:** confirmed by source.

### PM-11 — Medium — Promotion usage leaks on booking delete and departure cancellation

**Evidence:** `BookingService.create:193-202` increments the locked promotion count. `cancelPendingBooking:408-415` and `requestRefund:444-449` release it, but `delete:456-473` does not. `TourDepartureService.cascadeCancel:107-136` cancels active bookings without decrementing promotions.

**Reproduction:** Create a promotion-backed unpaid booking and delete it, or cancel its departure.

**Impact:** Limited-use promotions can appear exhausted after qualifying reservations are gone.

**Minimal fix:** Release usage exactly once for each eligible booking under the promotion lock, consistently across cancellation/deletion paths; define whether completed trips retain consumption.

**Tests:** Delete active and already-cancelled booking, cascade multiple bookings sharing a promotion, concurrent redemption/cancellation, rollback. **Status:** confirmed by source.

### PM-12 — Medium — Unpaid zero-total reservations cannot settle normally

**Evidence:** `BookingService.create:205-219` permits a zero total but always sets `PENDING`. `PaymentService.requireOutstandingBalance:278-286` rejects zero outstanding; `VnpayPaymentService.beginAttempt:82-92` rejects unpayable/small balances. Departure price allows zero (`TourDepartureRequest:16-18`).

**Reproduction:** Book a free departure or apply a 100% promotion.

**Impact:** Normal payment paths cannot settle the booking, so it may expire despite requiring no payment.

**Minimal fix:** Explicitly settle zero-total bookings on creation and create a consistent zero-value invoice, or explicitly reject unsupported zero-price bookings before reserving seats.

**Tests:** Free price and 100% promotion; invoice, confirmation, cancellation and expiry. **Status:** confirmed by source; UI treatment requires runtime verification.

### PM-13 — Medium — Reset and verification links are logged when SMTP is absent

**Evidence:** `EmailService.send:71-80` calls `logManualLink` when no mail host is configured; `:103-114` logs the full one-time link. The code calls this “dev-only” but does not check an active development profile.

**Reproduction:** Deploy without a mail host and request a password reset or registration verification; read application logs.

**Impact:** Anyone with log access can use a still-valid account-recovery token. Production misconfiguration can expose credentials via centralized log retention.

**Minimal fix:** Never log bearer links in production; ideally remove link logging entirely or require an explicit local-only opt-in with a production startup guard.

**Tests:** No-host behavior in production and development profiles; assert tokens and links never appear in production logs. **Status:** confirmed by source, conditional on configuration.

### PM-14 — Medium — Next cache revalidation assumes frontend receives backend host-only cookie

**Evidence:** `AuthCookieService.base:59-65` sets no Domain, so access cookies are host-only; frontend directly calls the backend per `fe-tour/AGENTS.md:24`. `fe-tour/lib/api.ts:146-156` calls the frontend's `/api/admin/revalidate`, whose `route.ts:23-29,36-49` forwards only cookies received by the frontend to backend `/api/auth/me`. Admin writes invoke this in `components/admin-tours.tsx:208`, `admin-catalog.tsx:324,348`, and `admin/tour-departures-dialog.tsx:79,102`.

**Reproduction:** Deploy frontend and backend on different hostnames, authenticate against the backend, and save a tour.

**Impact:** The browser does not send the backend's host-only cookie to the frontend; revalidation returns 401 and cached public content can remain stale. A successful write and subsequent revalidation error can also be confused by the UI.

**Minimal fix:** Use an authenticated, deployment-compatible server-to-server invalidation mechanism or an intentional same-origin proxy; report successful mutation separately from invalidation failure.

**Tests:** Browser integration on distinct hosts and same host; tour/catalog/departure mutation; expired session and revalidation failure. **Status:** source-confirmed conditional behavior; deployment topology and browser result unverified.

### PM-15 — Medium — Frontend caches dynamic availability despite live backend reads

**Evidence:** `fe-tour/lib/tours.ts:22-26,36-48` caches entire catalogue, featured and detail responses with `cacheLife(\"minutes\")`; `TourService.listTours:102-105,122-133` and `getTour:181-188` deliberately combine cached static content with live departure statistics. Booking creation changes slots at `BookingService:174-188,557-563` without frontend revalidation.

**Reproduction:** Warm a public tour page, then book or cancel its last seat from another session.

**Impact:** Visitors can see stale availability or departure status until Next cache refresh; backend locking still decides whether a booking succeeds.

**Minimal fix:** Keep availability uncached or separately fetched/revalidated; explicitly document any acceptable staleness. Do not assume Redis invalidation invalidates the independent Next cache.

**Tests:** Warm page, book/cancel last seat, verify list and detail; test multiple frontend instances. **Status:** confirmed by source; exact cache timing requires runtime verification.

### PM-16 — Medium — Generic booking list has an N+1 traveler fetch

**Evidence:** `BookingService.list:107-127` maps a page of entities to `BookingResponse.from`; `dto/response/BookingResponse.java:24-27` traverses `booking.getTravelers()`, a lazy `@OneToMany` (`model/Booking.java:90-91`), without a fetch plan in `BookingRepository:18-30` for the specification list.

**Reproduction:** List a page containing multiple bookings with distinct traveler collections in a fresh persistence context.

**Impact:** At least one additional collection query per booking is expected with default Hibernate fetching, increasing latency and database load.

**Minimal fix:** Batch-fetch traveler collections or fetch them in a second bounded query for the page; preserve correct pagination.

**Tests:** Count SQL statements for 1 versus 20 bookings and assert bounded query count; verify pagination and ownership. **Status:** source indicates N+1; actual query count depends on Hibernate settings and requires runtime verification.

### PM-17 — Medium — Successful payment deletion/status reversal leaves invoice stale

**Evidence:** `PaymentService.update:248-256` and `delete:261-271` recompute booking status. `recomputeBookingStatus:301-318` changes PAID back to PENDING when the successful sum falls, but only creates an invoice on transition *to* PAID and never voids or updates an existing invoice on reversal.

**Reproduction:** Admin marks a successful non-managed payment FAILED or deletes it from a PAID booking without refunds.

**Impact:** A PENDING/unpaid booking can retain a PAID invoice.

**Minimal fix:** Prefer immutable settled payment records with explicit reversals; synchronize invoice state and any reversal accounting atomically.

**Tests:** Delete/reverse sole and partial payments, existing invoice and refunds, retry. **Status:** confirmed by source.

## Architectural risks and operational verification

### PM-18 — High — Pending attempts can hold seats indefinitely

**Evidence:** `BookingRepository.findExpiryCandidates:21-27` excludes successful payments and pending VNP-prefixed attempts; `BookingService.expirePending:392-403` repeats the guard. `BookingExpiryJob:24-40` defaults the job to disabled. `VnpayPaymentService.reconcile:194-219` leaves inconclusive provider outcomes pending.

**Conditions/impact:** A provider outage, abandoned unresolved attempt, partial payment, or disabled expiry job can hold capacity indefinitely. Refusing to release a potentially charged attempt is a deliberate safety tradeoff, not itself evidence of overselling.

**Minimal fix:** Add operational aging/alerts and a safe reconciliation queue/manual escalation; explicitly configure and monitor expiry. Never release a potentially charged attempt solely because a timer elapsed.

**Tests:** Provider timeout/malformed result, later success, prolonged pending alert, job enabled/disabled, partial payment recovery. **Status:** source-confirmed risk; actual production settings and provider behavior unverified.

### PM-19 — Medium — Email delivery is best effort, not durable

**Evidence:** `AfterCommitMailDispatcher.dispatch:23-39` keeps only an in-memory callback; `EmailService:34-69,89-100` uses async sends and catches delivery errors.

**Conditions/impact:** Crash after commit, executor rejection, SMTP outage, or missing host loses notifications, including verification and password reset; business transactions can succeed without delivery.

**Minimal fix:** If reliable delivery is required, add the transactional outbox design below; otherwise document best-effort semantics and monitor failures.

**Tests:** Crash between commit and dispatch, SMTP outage/recovery, worker retry, no dispatch on rollback. **Status:** confirmed by source; actual failure rates unverified.

### PM-20 — Medium — Gross receipts are labeled revenue without refund subtraction

**Evidence:** `RevenueReportService.daily/byTour:23-40` uses `PaymentRepository.dailySuccessfulPayments/successfulByTour:67-73,85-89`, which sum successful payment amounts and do not join or subtract completed refunds.

**Conditions/impact:** After refunds, reports still show gross collected payments; if interpreted as net revenue, operators receive misleading figures. Gross revenue can be a valid intentional metric.

**Minimal fix:** Explicitly label these as gross receipts and separately report completed refunds and net receipts by a defined accounting period.

**Tests:** Partial/full DONE refund in same and later reporting periods; rejected/requested refund excluded from actual disbursements. **Status:** calculation confirmed by source; business definition requires confirmation.

### PM-21 — Low — Booking code has only 16 random bits per day

**Evidence:** `BookingService.create:210-212` uses four UUID hex characters after the date; `V2__create_schema.sql:196` imposes uniqueness.

**Conditions/impact:** Concurrent or high-volume same-day bookings can collide and one insert fails. The unique constraint prevents duplicate codes, but there is no visible retry.

**Minimal fix:** Use a longer collision-resistant identifier compatible with a new schema migration, or safely retry a unique-constraint collision.

**Tests:** Force code collision, verify retry/rollback and no duplicate seats or promotion consumption. **Status:** source-confirmed risk; production frequency unverified.

## Cross-cutting observations

* **Auth and ownership:** `JwtAuthenticationFilter:62-88` reloads the account and checks token version, current role and verification; `JwtService:42-52,55-70` signs and expires access tokens. Refresh tokens are hashed and rotated under lock (`RefreshTokenService:41-75`). Password reset revokes refresh and increments token version (`AuthService:178-193`). Security matchers explicitly allow staff selected operational routes but keep admin paths protected (`SecurityConfig:137-176`); booking owner checks are in `BookingService:595-619`. These are source observations, not proof all direct endpoints are safe. A completed booking can be marked completed by its owner via `BookingService.complete:357-368` without checking departure end; whether that is wrong depends on the intended policy.
* **Google and registration:** Google verifies identity and verified email before linking (`GoogleAuthService:55-78`); linking an unverified local account replaces its password and revokes refresh sessions (`:87-102`). Registration, verification, recovery and email changes are implemented (`AuthService:71-110,152-193,229-237`; `ProfileService:43-84`). Delivery and external identity verification are untested here.
* **Booking controls:** Creation locks departure and promotion (`BookingService:174-202,508-525`); user cancellation and refund lock booking and departure. Generic status changes use `BookingStateMachine:19-35`, but see PM-05 and PM-08. Cancellation cascade is not equivalent to dedicated cancellation (PM-03/04/11).
* **Payments:** Managed VNPay attempts use unique references and per-booking lock, signed notification amount checks, and a pending-attempt guard (`VnpayPaymentService:71-109,153-187,234-248`). The database has a partial unique provider transaction index (`V2__create_schema.sql:297-299`). The source still has the late-success gaps above. Staff cash creation is explicitly constrained to `CASH`/`SUCCESS` in `PaymentCrudController:44-52`; it records the entire remaining balance, not an operator-specified partial amount (`PaymentService:188-218`).
* **Schema:** Local migration filenames V1–V14 appear once each; no local Flyway version collision was found. `V2__create_schema.sql:174-183,196,262-299` includes capacity, code and provider-transaction constraints; V3 and V9 add case-insensitive email and Google-sub uniqueness. `application.properties:16,32-36` configures schema validation and Flyway. Applied checksums, actual shared schema, migration upgrades and query plans cannot be established without an isolated representative database.
* **Cache and pagination:** Redis stores stable content (`TourContentCache:35-63`) and several catalog writes invalidate after commit (`TourCacheInvalidator:30-53`); live backend stats are separately loaded (`TourService:107-137`). Next's independent response cache has the limitations in PM-14/15. Catalogue filter parsing and URL page construction are present (`fe-tour/lib/tour-filters.ts:68-95,111-142`). Admin search uses account-scoped session storage and clears it on identity changes (`lib/admin-private-search.ts:3-27`, `lib/user-state.ts:34-54`). Cross-tab/browser lifecycle and individual admin filters still need interactive tests.
* **Frontend routes and errors:** The current `fe-tour/app` includes public/customer pages and admin pages for bookings, payments, customers, departures/passengers, refunds, ratings and audit. Staff-filtered navigation exists in `lib/admin-navigation.ts:1-25`; the gate is `components/admin-gate.tsx:27-64,82-114`. `lib/auth.ts:88-116` retains stored session on non-auth service errors; `currentAccount:128-135` instead clears it on any error. Inspect caller-specific behavior before treating that inconsistency as a confirmed visible defect. Route reachability, loading/empty/error states, browser back/forward, duplicate network requests and cross-role direct navigation were not exhaustively executed.

## Updated project requirements matrix

Statuses refer to source evidence only; external operation remains unverified.

| Historical requirement | Current status | Current evidence / limitation |
|---|---|---|
| 1. Gmail **or** Facebook login | Implemented | Google token flow `GoogleAuthService:55-78`; real Google configuration/login unverified. Facebook is not necessary if “or” is the requirement; no Facebook implementation was established. |
| 2. At least three permission groups | Implemented, boundary verification needed | ADMIN/STAFF allow-list and USER booking matchers in `SecurityConfig:137-176`; staff nav in `admin-navigation.ts:1-25`. Validate direct APIs and role-switch tests at runtime. |
| 3. VNPay or MoMo | Partially implemented | VNPay initiation, IPN and QueryDr paths exist; PM-01–03 and provider/runtime verification prevent calling financial operation verified. MoMo not required by “or”. |
| 4. Spring Data JPA | Implemented | `tour/pom.xml:65-72`; repository and entity source. Real schema unverified. |
| 5. Spring Email | Implemented with reliability caveat | `tour/pom.xml:59-62`, `EmailService:34-100`; SMTP delivery unverified, PM-19. |
| 6. Separate frontend and backend | Implemented | `fe-tour/app/`, `tour/src/main/java/`. |
| 7. UI and at least approximately ten screens | Implemented in source, visual quality unverified | More than ten `page.tsx` routes under public and admin directories. Browser operation and visual quality not audited live. |
| 8. Project report | Unverified / out of audit | The historical requirements document explicitly excluded this deliverable; no claim about its completion. |
| 9. Organized source | Partially implemented / subjective | Layered backend and separate frontend; automated CI config exists at `.github/workflows/ci.yml`; no build or CI execution checked. |
| B1. Microservices (bonus) | Missing / optional | The inspected application is a single backend; service extraction is not required to fix current bugs. |
| B2. AI integration (bonus) | Unverified / optional | No AI flow was established by this inspection; do not infer absence across every artifact. |
| B3. Seminar technologies (bonus) | Partially implemented | JPA, Security, Redis, Swagger, VNPay and Cloudinary service source exist. RabbitMQ integration not found in inspected application source/dependencies. |
| B4. Cloud/internet deployment (bonus) | Unverified | Deployment artifacts/configuration alone do not establish an actual deployed, reachable service. |

## RabbitMQ readiness and minimal reliable design — recommendation only

**Present state:** `tour/pom.xml:38-121` declares mail, Redis, JPA and other starters but no AMQP starter. No `RabbitTemplate`, `@RabbitListener`, AMQP imports or Rabbit auto-configuration exclusion was found under `tour/src/main/java`; `TourApplication.java:3-11` has ordinary Boot auto-configuration. Do not rely on the old agent guide's claim that Rabbit auto-configuration is excluded: the current source does not establish it. No broker configuration or connection was tested.

**Existing email producers:** registration verification and resend (`AuthService:102-104,166-175`), password reset (`:152-159`), profile email change (`ProfileService:80-83`), booking creation and customer cancellation/refund (`BookingService:232,335-336,408-416,449-452,475-494`), and departure-cancellation cascade (`TourDepartureService:107-133`). The current “booking confirmed” subject is sent at PENDING creation, so name any event `booking.created`, not `booking.paid`, unless semantics are intentionally changed.

**Candidate events:** verification requested, password reset requested, booking created, booking cancelled; later add payment settled/refund status only if product requirements call for those emails. Avoid publishing unnecessary traveler PII.

**Minimal architecture:**

1. In the same database transaction as each business change, insert an outbox row with stable event ID, event type/version, aggregate ID, occurrence time, delivery state and only required payload. Rollback removes both business change and event. Recovery-token payloads need special handling: encrypt at rest with a separately managed key, restrict access and retention, avoid logs, expire/erase payload after delivery or token expiry; alternatively redesign token issuance at delivery while preserving atomicity and security. Hash-only token storage cannot reconstruct a reset link.
2. A bounded relay claims unsent rows using database locking/leases suitable for multiple instances, publishes persistent messages to a durable exchange/queue, uses publisher confirms **and unroutable-message handling**, and marks sent only after confirmed routing. Crash after publish may duplicate, so delivery is at least once, not exactly once.
3. A consumer validates schema, uses event ID for a durable inbox/deduplication record and retry state, and acknowledges only after processing. For SMTP, a crash after the provider accepts a message but before the inbox commit can still send twice: use an email provider's idempotency key if available; otherwise explicitly accept/mitigate occasional duplicate emails. Do not claim database deduplication alone makes SMTP exactly once.
4. Retry transient failures with bounded exponential delay and jitter using retry queues or equivalent; route permanent or exhausted messages to a dead-letter queue with diagnostics that exclude tokens and PII. Alert on outbox age, retries, DLQ depth and delivery failures; supply audited replay with the same event ID.
5. Test commit/rollback, publisher confirm loss/unroutable messages, relay restart/lease expiry, duplicate delivery, SMTP failure and ambiguous success, TTL/token expiry, dead-letter and replay. Run broker/database integration tests only against isolated disposable infrastructure.

## Prioritized repair checklist

- [ ] **P0 financial reconciliation:** PM-01, PM-02 and PM-03; preserve actual provider receipts and provide idempotent late/overpayment recovery.
- [ ] **P0 booking integrity:** PM-04 and PM-06; agree lock ordering and prevent counter edits from bypassing reservations.
- [ ] **P1 account and financial history:** PM-07, PM-09, PM-10 and PM-17; invalidate sessions and preserve consistent immutable payment/refund/invoice history.
- [ ] **P1 booking edge cases:** PM-05, PM-08, PM-11 and PM-12; handle partial payment, repricing, promotions and zero totals.
- [ ] **P1 security/operations:** PM-13 and PM-18; protect recovery links and surface aged unresolved holds.
- [ ] **P2 frontend/performance/reporting:** PM-14–16 and PM-20–21; align cache freshness, bounded query counts, financial labels and code collision handling.
- [ ] Agree delivery requirements before implementing PM-19/outbox; deploy broker only with retry, DLQ, recovery and monitoring.
- [ ] In an isolated environment, run existing suites and new regression tests, fresh and upgrade Flyway migrations, actual concurrency/barrier tests, role/ownership API matrix, real-browser navigation/error/cache checks, and sandbox-only provider/SMTP flows. Do not use the shared database for these tests.
