# MQ2 — transactional business email outbox

> Historical implementation report: refund support was removed during the dev merge.
> See [MQ2 merge results](task-mq2-merge-result.md) for current scope and migration blockers.

## Implementation
- `V18__business_email_outbox.sql` adds PostgreSQL outbox and delivery tracking tables.
- Booking creation, fully paid transition (including VNPay), confirmation, cancellation,
  expiry, departure cancellation and departure date changes enqueue in the business transaction.
- Existing `DONE` and `REJECTED` refund transitions use the refund ID and its pre-transition
  optimistic version as the event key. Re-requesting and rejecting again produces a new key;
  duplicate transitions do not enqueue. V19 adds the version without editing old migrations.
- Existing creation/cancellation email text is preserved; payment, confirmation and refund
  messages use new plain-text templates. Security emails remain on the existing path.
- Disabled RabbitMQ retains pending outbox events and does not send legacy business emails.
- The relay polls every 10 seconds by default (`RABBITMQ_OUTBOX_POLL_MS`), claims at most 10
  rows with `SKIP LOCKED` on its own scheduler, and recovers expired 5-minute claims. Publishing happens after the
  claim transaction; confirmed/routed messages are marked published using the claim token.
- Broker failures retain pending rows with exponential backoff capped at 5 minutes. Publisher
  confirms can be ambiguous; retries may republish the same stable versioned event ID.
- The existing MQ1 listener factory supplies three attempts and rejects exhausted messages to
  the existing DLQ. The queue contains only event IDs and version, never recipient or body.
- Delivery tracking atomically claims each event once before synchronous SMTP. Success becomes
  `SENT`; SMTP exceptions become `AMBIGUOUS` and are not resent automatically. A process crash
  after claiming leaves `SENDING`, which also requires manual investigation.
- No attempt is made to promise exactly-once SMTP. A pre-send configuration failure propagates
  through bounded listener retries to the DLQ without creating a delivery claim.

## Verification
From `tour/` (no `.env` import, broker, database or SMTP):
```powershell
.\mvnw.cmd "-Dtest=BusinessEmailOutboxTest,BusinessEmailWorkersTest,OutboxTransactionBoundaryTest,BusinessEmailTemplateTest,BookingServiceTest,PaymentServiceTest,RefundServiceTest,VnpayOutboxIdempotencyTest,TourDepartureCancelCascadeTest,RabbitFoundationTest,AfterCommitMailDispatcherTest" "-Dspring.config.import=" test
```
Result: **136 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
Focused tests use mocks at database and external-service boundaries. They check a real Spring
transaction interceptor/manager with a mocked JDBC connection (including rollback invocation),
stable rejection-cycle keys, duplicate IPN behavior, simulated outage/recovery, duplicate
delivery, retry advice, ambiguous SMTP and templates. A mock is **not** evidence of
PostgreSQL rollback, locking, Flyway execution, real publisher confirms or broker DLQ behavior.
No live service, shared database, real `.env`, Git command or full regression suite was used.

## Operational checks and recovery
- Before deployment, test migrations V18–V19, rollback, concurrent refund updates, competing relay claims, crash recovery,
  repeated IPNs and SMTP/DLQ behavior against a dedicated disposable PostgreSQL and broker.
  These end-to-end acceptance checks were not run under the no-live-services constraint.
- Configure SMTP before enabling RabbitMQ; otherwise messages exhaust retries into the DLQ.
- Monitor counts and oldest age by outbox `publish_status`, delivery `status`, and queue/DLQ
  depth; never log recipient addresses or payloads. Alert on stale `SENDING` and `AMBIGUOUS`.
- For `SENDING`/`AMBIGUOUS`, check the mail provider using authorized procedures before any
  operator-controlled replay. Resetting a delivery without confirmation can send duplicates.
  For pre-send configuration failures, correct SMTP and inspect the DLQ before manual replay.
- The tables hold recipient addresses and booking details (PII). Restrict DB access, set a
  retention policy and delete only reconciled terminal records in delivery-then-outbox order;
  do not delete pending, DLQ-referenced or ambiguous records. No automatic retention is provided.
- A durable queue plus SMTP is not an outbox/external-service distributed transaction;
  classic dead-letter routing may lose messages when its target is unavailable.
