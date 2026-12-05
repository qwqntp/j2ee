# MQ4 — in-app notifications

## Implemented so far
- Added durable `tour.notifications.inapp` and `tour.notifications.inapp.dead` queues,
  with distinct `inapp` and `inapp.dead` routing keys and existing retry infrastructure.
- Added V23 with independent per-recipient outbox publication state and persistent
  notification rows, recipient/event uniqueness, history index and partial unread index.
- Added recipient-scoped notification history, unread count and read updates.
- API: `GET /api/notifications?page=0&size=20` (size 1–100),
  `GET /api/notifications/unread-count`, `PATCH /api/notifications/{id}/read`,
  `PATCH /api/notifications/read-all`. The authenticated principal supplies the recipient.
- Booking-created, payment-succeeded, confirmation, cancellation, expiry and departure
  rescheduling now write independent in-app intents with the business transaction.
- Verified VNPay failures create an owner-only event keyed by payment attempt; repeated
  IPNs and unresolved outcomes do not create a second event.
- The relay uses confirmed `inapp` publishing, lease-based recovery and bounded backoff;
  its consumer inserts from server-side outbox data with event/recipient deduplication.
- Owner recipients and active ADMIN/STAFF operators are selected by event type. V24 marks
  recipient scope; operator access is rechecked against current DB roles at consumption and
  on every API read/update. Existing unclassified rows default conservatively to operator.
- Password changes enqueue an owner-only in-app event using account/token-version identity,
  including when RabbitMQ is disabled.
- No additional configuration has been introduced.

## Verification
- Offline focused run of notification, HTTP security, transaction-boundary and auth tests:
  176 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS.
- The new topology test failed before the queue declarations were added.
- No database or broker was contacted; V23 SQL and real broker declarations are unverified.

## Remaining work
- Tests exercise the Spring transaction interceptor with mocked JDBC and MockMvc authorization;
  mocks do not establish PostgreSQL rollback, uniqueness, SQL or broker-delivery behavior.
- Verify V23, duplicate delivery, authorization and outage recovery using disposable services
  before deployment. Reconcile the previously documented unknown V19 migration history.
