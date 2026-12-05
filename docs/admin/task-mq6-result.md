# MQ6 — scheduled booking and departure reminders

## Implementation
- Added an opt-in scheduled job using the existing `Clock`, booking hold duration, and bounded candidate scans.
- Payment reminders are owner-only in-app events for pending bookings with an outstanding balance, due within the configured lead window.
- Unresolved pending VNPay attempts suppress payment reminders, matching existing expiry eligibility.
- Confirmed future bookings receive an in-app and business-email departure reminder.
- Candidate scans exclude already-enqueued reminders. Per-booking transactions re-lock and recheck eligibility before enqueue.
- Deterministic keys plus existing unique constraints make retries, restarts, and concurrent instances idempotent.
- In-app consumption and email preflight recheck booking status, owner/address, payment state, current departure status/date, and timing; stale reminders are skipped.
- Reused the existing transactional in-app and business-email outboxes, RabbitMQ relays, consumers, and synchronous email sender. No new queue or API was added.
- Existing booking expiry, payment, inventory, and cancellation code paths were not changed.

## Configuration and migration
- `BOOKING_REMINDERS_ENABLED=false` by default; set `true` to enable scheduled scans.
- Defaults: `BOOKING_REMINDERS_INTERVAL_MS=60000`, `BOOKING_REMINDERS_BATCH_SIZE=100`.
- `BOOKING_PAYMENT_REMINDER_LEAD_MINUTES=15` uses the existing `BOOKING_HOLD_MINUTES=30`; no payment reminder is scheduled when the hold is not longer than its lead.
- `BOOKING_DEPARTURE_REMINDER_LEAD_HOURS=24`.
- Reminders remain pending in the existing outboxes while RabbitMQ is disabled; enable `RABBITMQ_ENABLED` and configure the existing broker/email setup for delivery.
- Added `V25__booking_reminders.sql`: reminder reference timestamps on the in-app outbox, nullable booking/date metadata on the business-email outbox, and partial candidate indexes. The booking reference uses `ON DELETE SET NULL`; reminders for deleted bookings are suppressed.
- V25 was not applied. Prior reports note an unresolved V19 migration-history discrepancy; reconcile histories before deployment.

## Verification
- Offline focused run: 159 tests, 0 failures, 0 errors, 0 skipped; `BUILD SUCCESS`.
- Covered bounded scheduling windows, disabled mode, eligibility boundaries, partial/settled payments, unresolved VNPay, owner/address and departure changes, deterministic keys, stale-consumer suppression, transaction rollback, and existing booking/payment/expiry/cancellation behavior.
- Command used from `tour/`:
  `.\mvnw.cmd -o '-Dspring.config.import=' '-Dtest=BookingReminderCandidatesTest,BookingReminderJobTest,BookingReminderEligibilityTest,BookingReminderServiceTest,BusinessEmailOutboxTest,BusinessEmailWorkersTest,InAppEventOutboxTest,InAppWorkersTest,OutboxTransactionBoundaryTest,BusinessEmailTemplateTest,EmailServiceTest,BookingExpiryJobTest,BookingExpiryServiceTest,BookingServiceTest,PaymentServiceTest,TourDepartureCancelCascadeTest,VnpayOutboxIdempotencyTest' test`
- No `.env`, Git command, live service, shared database, or external mail/broker endpoint was accessed.

## Limitations
- Database/broker/SMTP integration and Flyway execution were not run; mock-based tests do not validate PostgreSQL query execution, migrations, or real delivery.
- SMTP outcome ambiguity follows the existing business-email policy and requires manual reconciliation; accepted mail cannot be recalled if business state changes afterward.
