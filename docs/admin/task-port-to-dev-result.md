# Port to dev — progress and result

## Plan and checklist

- [x] 1. Port accurate checkout, invoice and footer copy with focused frontend tests.
- [x] 2. Guard manual payment success on cancelled bookings and test the affected paths.
- [x] 3. Add disabled-by-default stale-booking expiry, conservative locking/rechecks, audit and tests.
- [x] Verify the requested database-free backend and frontend commands and document results and limitations.

Work is based on `port-quick-fixes` at `33b8b1d`; no stash or Git state will be modified. No migrations, dependencies, callback handlers, SecurityConfig, refund logic, or cache configuration are planned.

## Verification baseline

Before changes: backend 804 tests passed, 0 failed/skipped; frontend 275 passed. Backend test process was isolated from configured/shared databases by overriding configuration import and datasource URL. Focused checkout copy tests: 2 passed after implementation.

Part 2: `PaymentService.create` and `update` now reject newly successful manual payments for cancelled bookings; existing-success retries retain existing behavior. Focused service and staff controller tests: 35 passed. `applyCallback` remains untouched: when a signed full-amount success follows a partial payment, dev records only the remaining balance; an operator must reconcile the provider's actual charge against recorded payments and resolve any overcharge manually.

Part 3: focused expiry, audit and booking tests: 64 passed. Stash ordering changed during this task: the `feature/redis` stash is now `stash@{1}`, not `stash@{0}`; neither was applied or changed.

Final: `.\mvnw.cmd "-Dtest=!*IntegrationTests,!TourApplicationTests" test` passed **815 tests**, 0 failures/errors/skips, using the isolated datasource/config overrides above. `npm.cmd test` passed **277 tests** in 51 files; `npm.cmd run lint` passed and `npm.cmd run build` passed with TypeScript and static generation. The initial frontend suite exposed an inline-source assertion, updated to verify the same wording through its shared constant.

## Expiry behavior and configuration

The job selects PENDING bookings created strictly before the cutoff, excluding any with a SUCCESS payment or a pending VNPay `VNP`-prefixed attempt. It takes a booking lock in a new transaction per candidate and rechecks age, status, any SUCCESS payment and valid managed VNPay attempts. An unresolved attempt stays protected even after its payment URL expires. The shared dedicated-cancellation core releases seats and promotion usage, saves CANCELLED and queues cancellation mail after commit. `BOOKING_EXPIRED` is recorded with a null system actor in the same transaction. Each successful expiry is logged; a failed item is logged and the next candidate is attempted.

| Environment variable | Default | Bound |
|---|---:|---|
| `BOOKING_EXPIRY_JOB_ENABLED` | `false` | opt in with `true`; test profile disabled |
| `BOOKING_HOLD_MINUTES` | `30` | minimum 1 |
| `BOOKING_EXPIRY_INTERVAL_MS` | `60000` | scheduler fixed delay |
| `BOOKING_EXPIRY_BATCH_SIZE` | `100` | clamped 1–1000 |

Multiple instances may schedule the same batch. The booking lock and status recheck prevent duplicate cancellation, but there is no distributed scheduler; failures or a permanently failing oldest candidate can delay later entries. Reconcile unresolved VNPay attempts with the provider before expecting expiry.

## Files changed

New: `fe-tour/lib/checkout-copy.ts`, `checkout-copy.test.ts`; `tour/src/main/java/com/j2ee/tour/service/BookingExpiryJob.java` (`expire`) and `BookingExpiryService.java` (`expirePending`); `tour/src/test/java/com/j2ee/tour/service/BookingExpiryJobTest.java` and `BookingExpiryServiceTest.java`; this result file.

Existing shared files:

- `fe-tour/app/(public)/tours/[id]/page.tsx` (`TourDetailContent`), `fe-tour/components/invoice-view.tsx` (`InvoiceView`), `fe-tour/components/site-footer.tsx` (`SiteFooter`): copy only. `fe-tour/lib/payment-copy.test.ts` checks the shared notice is wired into both views. Search of frontend TSX for demo/preview/sample found no other clear stale text.
- `tour/src/main/java/com/j2ee/tour/service/PaymentService.java`: `create`, `update`, new `rejectCancelledSuccess`.
- `tour/src/main/java/com/j2ee/tour/service/BookingService.java`: `cancel`, new `expirePending` and `cancelPendingBooking`; generic PUT uses its existing lower-level cancellation behavior unchanged.
- `tour/src/main/java/com/j2ee/tour/repository/BookingRepository.java`: `findExpiryCandidates`; `PaymentRepository.java`: `existsByBookingBookingIdAndPaymentStatus`.
- `tour/src/test/java/com/j2ee/tour/service/PaymentServiceTest.java`, `BookingServiceTest.java`, `tour/src/test/java/com/j2ee/tour/controller/StaffPaymentControllerTest.java`: focused regression tests.
- `tour/src/main/resources/application.properties`, `tour/src/test/resources/application-test.properties`, `tour/.env.example`, `tour/README.md`: opt-in configuration and documentation.

Deliberately skipped: invoice endpoint/helper, Swagger and rating changes, old booking PUT state machine, revalidation, `SecurityConfig`, signed callbacks, VNPay handlers, refund logic, cache settings and eviction. No migrations or dependencies added.

## Manual verification on a disposable local database

1. Ensure the backend is connected to a **disposable local PostgreSQL database**, not a shared or production database. Configure local SMTP or a local mail capture server if mail delivery is to be checked.
2. In the backend process environment, set `BOOKING_EXPIRY_JOB_ENABLED=true`, `BOOKING_HOLD_MINUTES=1`, and optionally `BOOKING_EXPIRY_INTERVAL_MS=10000`. Start one backend instance.
3. Create a future departure with available seats and an eligible promotion; reserve a booking without paying. Record the booked-seat count, promotion usage and booking ID.
4. After the hold and next scheduled run, confirm the booking is CANCELLED, the seats and promotion usage were released once, and the admin audit page contains `BOOKING_EXPIRED` for that ID. Confirm cancellation mail in the local mail sink.
5. Separately confirm a booking with a successful payment and one with an unresolved managed VNPay attempt remain pending. Do not initiate real payments. Disable the flag and stop the local service afterward.

## Limits

No real PostgreSQL query, lock contention, concurrent-instance scheduler or SMTP delivery was tested; mocks do not establish database locking or query performance. The unchanged signed callback can still arrive after expiry and does not reject cancelled bookings; an operator must reconcile any late provider payment. **Environment-file constraint:** the requested `next build` automatically reported loading `fe-tour/.env.local`; its contents were not inspected by the agent, but the build process did read it. Backend tests override the optional environment-file import.
