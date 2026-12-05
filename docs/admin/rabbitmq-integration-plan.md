# Hành Trình — RabbitMQ Integration Plan

Date: 2026-12-04
Status: Proposed roadmap. MQ1 was assigned previously; implementation and cloud connectivity are not yet verified.
Scope: Spring Boot monolith (tour/) + Next.js (fe-tour/). Implement ONE task at a time.

## 1. Architecture

Use CloudAMQP RabbitMQ for asynchronous email and persistent in-app notifications. PostgreSQL remains authoritative; Redis remains a cache. Consumers stay inside the Spring Boot application.

```mermaid
flowchart TD
    FE["Next.js"] <-->|REST| BE["Spring Boot"]
    BE <-->|Business data + outbox| DB[("PostgreSQL")]
    DB --> RELAY["Background outbox relay"]
    RELAY --> MQ["RabbitMQ exchange"]
    MQ --> E["Business email queue"]
    MQ --> S["Security email queue"]
    MQ --> N["In-app queue"]
    E --> SMTP["Email consumer / SMTP"]
    S --> SMTP
    N --> NC["Notification consumer"]
    NC --> ND[("Notifications table")]
    ND --> FE
```

Example: a verified VNPay IPN updates payment, booking, invoice and outbox in the same transaction. After commit, the backend returns the existing acknowledgement. The relay subsequently publishes the notification event; email and in-app consumers handle deliveries independently.

**Out of scope:** moving payment verification, booking/payment transitions, pricing, seat allocation, refund processing, invoice creation or authorization into queues.

## 2. Proposed events

Verify actual service transitions and recipient eligibility before enabling any event. Do not invent missing business flows. A pending/unresolved VNPay attempt is not a failed payment.

| Event | Email | Customer in-app | Admin/staff in-app |
|---|---|---|---|
| Booking created | Yes | Yes | Yes |
| Payment succeeded | Yes | Yes | Yes |
| Payment failed | No | Yes | No |
| Booking confirmed | Yes | Yes | No |
| Booking cancelled | Yes | Yes | Yes |
| Booking expired | Yes | Yes | No |
| Refund requested | No | Yes | Yes |
| Refund succeeded | Yes | Yes | Yes |
| Refund rejected | Yes | Yes | No |
| Tour cancelled | Yes | Yes | Yes |
| Departure rescheduled | Yes | Yes | Yes |
| Payment deadline reminder | No | Yes | No |
| Departure reminder | Yes | Yes | No |

Refund and departure-change events are conditional on verified existing workflows. Customers receive only their own authorized notifications; staff/admin audience follows current operational permissions.

| Account event | Security email | In-app |
|---|---|---|
| Registration verification | Yes | No |
| Resend verification | Yes | No |
| Forgot password | Yes | No |
| Email change verification (if supported) | Yes | No |
| Password changed | Yes | Yes |

## 3. Shared reliability rules

- Durable exchange/queues, persistent versioned JSON messages, stable event IDs.
- Transactional outbox saved with business mutations. Relay claims bounded batches safely, recovers abandoned claims, takes network calls outside business transactions and backs off on outages. Start with configurable 5–10s polling to limit remote DB traffic.
- Mark publication complete only after positive publisher confirm and no unroutable return; track each channel, including partial fan-out.
- ACK after successful handling; bounded delayed retries (e.g. 10s, 30s, 120s), DLQ on permanent/exhausted failures. Confirm chosen queue features fit the CloudAMQP plan.
- Deduplicate by stable event, recipient and channel using database uniqueness. SMTP cannot guarantee exactly-once delivery; track ambiguous outcomes rather than blindly resending.
- Never log secrets. No plaintext reset/verification credentials in messages or DLQs.
- Broker outage must not disable booking/payment APIs. Pending outbox survives. Define disabled-mode policy; never silently drop events or send through both legacy and MQ paths.
- Document sanitized operational metrics, retention and safe manual recovery.

## 4. Implementation roadmap

### MQ1 — RabbitMQ foundation
Status: previously assigned. Read docs/admin/task-mq1-result.md if available.
- Add Spring AMQP and configure existing backend RABBITMQ_URL (AMQPS), preserving TLS certificate/hostname verification.
- Add durable business email topology, JSON serialization, persistent publishing, confirms/returns, bounded retry and DLQ.
- Support broker-disabled local/test mode. Do not migrate existing emails yet.
- Acceptance: focused tests pass, backend starts in disabled mode, manual cloud connection/topology check documented without sending email.
- Report: docs/admin/task-mq1-result.md.

### MQ2 — Transactional outbox and business emails
Depends on MQ1.
- Add new Flyway migrations for outbox and delivery tracking; do not edit applied migrations. Implement recoverable relay, deduplication, retry and failure handling.
- Reuse mail service/templates. Start with booking created, then successful payment, booking confirmation, cancellation and expiry. Include existing refund and departure-change events only where verified.
- Preserve payment/IPN, booking, capacity and invoice semantics; avoid duplicate legacy/MQ sends.
- Acceptance: rollback emits nothing; broker outage preserves pending work; recovery delivers it; duplicate IPNs/events do not create duplicate logical deliveries; retry/DLQ and ambiguous SMTP outcomes tested.
- Report: docs/admin/task-mq2-result.md.

### MQ3 — Account-security email
Depends on MQ2.
- Separate security email queue and consumer. Migrate registration verification, resend and password reset; email-change and password-change notices where supported.
- Preserve token issuance, hashing, expiry, single-use behavior, rate limits, anti-enumeration and Google login.
- Use protected short-lived server-side delivery references; recheck intended recipient and token freshness before sending. No plaintext secrets in queues, ordinary outbox data or DLQs.
- Acceptance: valid jobs deliver existing templates, expired/superseded jobs skip safely, retry cannot create extra valid tokens, relevant auth tests pass.
- Report: docs/admin/task-mq3-result.md.

### MQ4 — In-app notifications backend
Depends on MQ2; integrate password-changed event from MQ3.
- Notification table: recipient, event ID, type, title/body, safe internal link, timestamp and read state.
- Separate in-app routing, queue and idempotent consumer. Wire eligible events in section 2.
- Authenticated paginated list, unread count, mark one read and mark all read APIs. Compact DTOs, bounded pages, recipient resolved server-side.
- Acceptance: duplicate deliveries cannot create duplicate records, unread counts accurate, roles/ownership enforced, pagination works. Never expose reset links or sensitive payment details.
- Report: docs/admin/task-mq4-result.md.

### MQ5 — Notification UI
Depends on MQ4.
- Add bell, unread badge, recent dropdown and notification history for USER / ADMIN / STAFF.
- Mark one/all read, navigate to authorized internal routes, loading skeleton, empty/error states and subtle motion.
- Reuse forest/ivory design and shared toast. Responsive, accessible and keyboard-friendly.
- Start with bounded polling (e.g. 30s while visible), refresh on focus/open/read; stop on logout/hidden tab. No WebSocket/SSE requirement.
- Acceptance: counter, history and read actions work; account switch/logout clears private cached state; mobile and keyboard checks pass.
- Report: docs/admin/task-mq5-result.md.

### MQ6 — Payment and departure reminders
Depends on MQ2 + MQ4.
- Use current booking expiry/departure times and existing scheduler conventions. Proposed configurable times: 15min before payment deadline where the hold is long enough; 24h before departure.
- In-app payment reminder; email + in-app departure reminder.
- Recheck eligibility before dispatch; suppress stale, paid or cancelled reminders; do not encourage duplicate payment on unresolved VNPay attempts.
- Deterministic event keys, concurrent scheduler safety and bounded catch-up on restart. No changes to expiry duration or business state.
- Acceptance: clock-based due/not-due/stale and duplicate/restart tests pass.
- Report: docs/admin/task-mq6-result.md.

## 5. Agent execution rules

- Read applicable AGENTS.md and preceding MQ report before each task. Work only on the assigned scope; no intermediate design approval for routine decisions.
- Do not run Git commands, commit or push. Never read, print or modify real .env files. Examples use placeholders only.
- No live CloudAMQP, SMTP, shared database or VNPay calls during automated tests. Use synthetic data and isolated services.
- Run focused tests and compile/type checks per task. Full regression once before integration/merge. Investigate unrelated existing failures separately; do not weaken assertions.
- Report actual test results, changes, config/migrations, limitations and manual checklist in at most 80 lines.
- Review MQ1 report and manually verify connectivity before MQ2. Final integration checks outage recovery, role isolation, regression suite and Docker-compatible environment documentation.

## 6. Completion tracker

- [ ] MQ1 — Foundation + connection verification
- [ ] MQ2 — Outbox + business emails
- [ ] MQ3 — Security emails
- [ ] MQ4 — In-app notification backend
- [ ] MQ5 — Notification UI
- [ ] MQ6 — Reminders
- [ ] Final integration regression + documentation

Admin UI overhaul, unrelated bug fixes, Spring AI and Docker packaging are separate workstreams.
