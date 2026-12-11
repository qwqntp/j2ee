# Secure email change — implementation status

## Status

Implementation is present in `tour/` and `fe-tour/`. Security-review fixes have been applied, but database concurrency and end-to-end delivery verification are incomplete. Do not deploy this change as verified production-ready functionality.

## Workflow

- The account's current email remains authoritative while a separate `pending_email` awaits verification. Profile updates no longer directly change the login email.
- A change request requires the current password or, for an account without a password, an expiring, single-use proof sent to the current verified address.
- The pending address receives an expiring, single-use verification link. Resend replaces the token; cancel invalidates the pending request.
- Verification rechecks uniqueness, updates the account and customer email, invalidates recovery tokens, increments the access-token version, revokes refresh tokens, and sends a notice to the former address.
- The profile shows the current and pending addresses separately and supports requesting, resending, and cancelling. The dedicated verification page handles invalid or expired links and requires sign-in again after success.
- `V27__secure_email_change.sql` adds the pending email and extends token and outbox constraints. It has not been applied as part of this task.
- The existing security-email outbox is used when enabled; the disabled path sends after commit on a best-effort basis.
- New security emails use the existing branded multipart templates. Proof values are HTML-escaped and are not included in delivery errors.
- Password reset and registration-email verification acquire the account lock before the token lock, matching email-change completion. A unique-email index violation during verification is translated to a conflict and rolls back the transaction.

## Verification

- Frontend: `npm.cmd test` passed: 68 files, 410 tests.
- Frontend: `npx.cmd --no-install tsc --noEmit --incremental false` passed.
- Frontend focused ESLint and 33 focused tests were reported passing. The separate profile interaction suite could not start because its `PROFILE_TEST_DEPS`/`jsdom` setup was unavailable.
- Backend: after the review fixes, 226 selected tests were reported passing, followed by 44 focused tests covering additional integrity-error and secret-logging cases. An offline package build with tests skipped was reported passing. The full backend test suite has not been run.
- An earlier profile test run failed because it still expected the old immediate-change behavior; the later selected backend run included profile tests. The full suite remains unverified.

## Open risks and gaps

- No isolated PostgreSQL or Docker instance was available. Flyway execution, uniqueness races, transaction rollback, and lock ordering under concurrent operations have not been verified against PostgreSQL.
- New-route HTTP integration, login and password reset using the original address while a change is pending, and end-to-end invalidation of old reset links were not tested.
- RabbitMQ-enabled and disabled dispatch paths were tested with mocks, not a live broker or SMTP server.
- Lock ordering and unique-index conflict handling were checked with unit tests; the migration's constraint and index names were checked against existing migration files. These checks do not prove PostgreSQL deadlock behavior, rollback, or migration execution.
- Existing rate limiting is in-memory and therefore applies per application instance.

No production data was modified, no real `.env` files were read, and no push was performed.
