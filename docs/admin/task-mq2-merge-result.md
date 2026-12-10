# MQ2 dev merge results

## Working-tree integration
- Removed the restored Refund entity, service, service test, MQ2 refund events, templates and tests.
- Kept dev's paid-booking cancellation restrictions and departure cascade invoice voiding;
  cancellation and rescheduling notifications use the transactional outbox.
- Reviewed the automatically merged booking/payment, RabbitMQ configuration and email changes.
  V18 business email outbox migration remains unchanged.
- Working-tree Java files contain no conflict markers. Git's seven unmerged index entries remain:
  updating the index requires staging, outside the requested read-only Git command scope.
  The user must stage the resolved files and the three deletions after reviewing them.

## Migration blocker
- V16 drops `public.refunds`; V19 attempts `ALTER TABLE refunds ADD COLUMN refund_version`.
  V19 therefore fails when run after V16 against a fresh database.
- V19 is preserved: its presence only as an added local file does not prove it was never
  applied elsewhere. No database was accessed. An authorized operator must confirm migration
  history across relevant databases before removing it or deciding a safe migration strategy.
- Do not run `spring-boot:run` against a database until this blocker is resolved.

## Verification
- Offline compile: `.\mvnw.cmd -o "-Dspring.config.import=" -DskipTests compile` — BUILD SUCCESS.
- Offline focused test run: 123 tests, 0 failures, 0 errors, 0 skipped — BUILD SUCCESS.
- Tests covered messaging, transaction boundaries, booking, payment, VNPay duplicate handling,
  departure cancellation, templates and MQ1 foundation. Database and broker boundaries use mocks;
  real migration, locking, delivery and recovery remain unverified.
- No live services, shared databases, real `.env`, commits or pushes were used.
