# MQ3 — security email

## Implemented
- Added durable `tour.notifications.security` and `tour.notifications.security.dead`
  queues, with separate `security` and `security.dead` direct-exchange bindings.
- The existing bounded listener retry configuration remains available to a future consumer.
- Added AES-256-GCM token encryption with a fresh random nonce and event-ID authentication.
- V20 defines a separate security outbox, encrypted-secret table and delivery tracking table.
  The outbox writer requires an existing transaction and stores only a hash and ciphertext.
- V22 adds leased `PREPARING` claims. Expired claims are republished by the relay; a fenced
  transition to `SENDING` is required before SMTP. Busy claims are retried, never acknowledged.
- Added relay, delivery claim and consumer components. The relay publishes only event
  IDs; an ambiguous publish is rescheduled with the same ID. Duplicate delivery claims are skipped.
- Added synchronous security HTML delivery and a database-backed freshness query checking
  token hash, type, expiry, use, current address and verification state under account/token locks.
  Stale secrets are deleted; SMTP failures are marked ambiguous rather than blindly retried.
- Registration, resend, password reset and profile email-change verification now enqueue
  within their existing transactions when RabbitMQ is enabled. Disabled mode retains the
  legacy after-commit mail path, except manual token links are no longer logged.
- Successful password reset and authenticated password change enqueue a token-free security
  notice. V21 extends the outbox event constraint; disabled mode retains the previous behavior.
- Set `RABBITMQ_SECURITY_EMAIL_KEY` to a securely generated base64-encoded 32-byte key;
  this is required at startup when RabbitMQ is enabled. Use a secret manager, not source
  control. Keep the key stable until all encrypted pending items have been resolved.
- Security has a dedicated scheduler, independent queue and consumer; broker outages leave
  committed events pending. SMTP outcome ambiguity requires manual investigation.

## Verification
- Focused offline Maven run of security messaging, auth, profile and email tests:
  112 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS.
- Tests exercise the configured transaction interceptor, JSON adapter, actual retry advice,
  publisher confirms with a mocked RabbitTemplate, and expiration during SMTP preflight
  and the fenced `SENDING` transition.
- The transaction-boundary test exercised Spring's transaction manager against a mocked JDBC
  connection, including rollback; it does not prove actual PostgreSQL rollback.
- Database and SMTP are mocked; SQL syntax, lock ordering, expiration races and actual mail
  delivery have not been verified against PostgreSQL or an SMTP server.
- Expiry is checked again immediately before SMTP invocation, but a message can expire
  while SMTP is in progress or after acceptance; an external email cannot be recalled.
- The new topology test failed before the queue declarations were added.
- No live service, shared database, Git command or real `.env` was accessed.

## Remaining work and precautions
- Pre-SMTP preparation failures release the claim and reach the bounded listener retry/DLQ.
  Once SMTP is attempted, failures are ambiguous and are not automatically resent.
- A crash or uncertain database commit after the `SENDING` transition can leave a message
  unsent but indistinguishable from a possible SMTP send; investigate rather than auto-resend.
- Busy claims may exhaust listener retries into the DLQ before the 30-second lease expires;
  the relay republishes expired preparations. DLQ copies must be inspected before replay.
- Hourly cleanup removes at most 100 terminal or expired/superseded token ciphertexts per run.
  It excludes `SENDING` claims; operators must investigate crashes/stale claims manually.
- Verify startup wiring, concurrent token changes, email templates and outage recovery with
  an isolated disposable PostgreSQL, broker and SMTP sink.
- Preserve the existing disabled-broker behavior, token semantics and auth API contracts.
- Add focused security, transaction, disabled-mode and outage-recovery tests.
- The prior merge report records unknown V19 application history. V19 is currently absent from
  the working tree; an authorized operator must reconcile relevant Flyway histories before
  database deployment. No database verification was performed here.

## Manual verification after implementation
- Check Flyway history and migrate a disposable database, then test rollback and token expiry.
- With a disposable broker and SMTP sink, verify queue isolation, outage recovery and deduplication.
- Verify no raw token appears in outbox rows, broker messages, dead letters or application logs.
