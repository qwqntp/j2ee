# Backend — `tour/`

Spring Boot 4.1.1 REST API for the tour booking project. Java 21, PostgreSQL, Flyway,
Spring Data JPA/Hibernate, Spring Security + JWT, optional Redis read cache, Spring Mail,
VNPay Sandbox payments and springdoc OpenAPI.

The front end lives in [`../fe-tour`](../fe-tour); the API contract is
[`../docs/api-spec.md`](../docs/api-spec.md).

## Prerequisites

- Java 21 (`pom.xml` sets `java.version=21`).
- PostgreSQL. The default datasource is `jdbc:postgresql://localhost:5432/tour` with user/password
  `postgres`/`postgres`.
- Optional: Redis (the read cache is enabled by default), an SMTP server, VNPay Sandbox
  credentials, a Google OAuth client ID.

The Maven wrapper is committed (`mvnw`, `mvnw.cmd`, `.mvn/wrapper`), so a global Maven install is
not required. It downloads Maven 3.10.0 on first use.

## Configuration

`src/main/resources/application.properties` imports an optional `.env` file from this directory:

```properties
spring.config.import=optional:file:.env[.properties]
```

Copy the template and edit it:

```bash
cp .env.example .env        # Windows: copy .env.example .env
```

Notes:

- `.env` uses **Java properties syntax** (`KEY=value`), not shell `export` syntax.
- Replace the `change-me` placeholders in the copied file. If you leave a datasource line out,
  the default from `application.properties` applies (`postgres`/`postgres` locally).
- OS environment variables override values from `.env`; command-line arguments override both.
- Never commit `.env` (ignored by [`../.gitignore`](../.gitignore)).
- There are no production Spring profiles. Tests activate the `test` profile with
  `@ActiveProfiles("test")`, which loads `src/test/resources/application-test.properties`.
- `spring.jpa.hibernate.ddl-auto=validate`: schema changes must be new Flyway migrations, never
  entity-only changes.

## Environment variables

`JWT_SECRET` is the only value that must be set for a normal local start; everything else has a
safe default or disables the related integration when blank.

### Database, Flyway and cache

| Variable | Purpose | Required? | Example placeholder |
|---|---|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL | No (defaults to local `tour`) | `jdbc:postgresql://localhost:5432/tour` |
| `SPRING_DATASOURCE_USERNAME` | Database user | No (default `postgres`) | `postgres` |
| `SPRING_DATASOURCE_PASSWORD` | Database password | No (default `postgres`) | `change-me` |
| `SPRING_FLYWAY_ENABLED` | Run migrations at startup | No (default `true`) | `true` |
| `SPRING_CACHE_TYPE` | Spring cache provider | No (default `redis`; set `none` without Redis) | `redis` |
| `SPRING_CACHE_TTL` | Tour read-cache TTL | No (default `PT10M`) | `PT10M` |
| `SPRING_DATA_REDIS_URL` | Redis connection | No (default `redis://localhost:6379`) | `redis://localhost:6379` |
| `SPRING_DATA_REDIS_TIMEOUT` | Redis command timeout | No (default `1s`) | `1s` |
| `SPRING_DATA_REDIS_CONNECT_TIMEOUT` | Redis connect timeout | No (default `1s`) | `1s` |

### Booking expiry

The stale pending booking job is disabled by default. Enable it only for a deliberately
chosen database with `BOOKING_EXPIRY_JOB_ENABLED=true`. `BOOKING_HOLD_MINUTES` defaults
to 30 (minimum 1), `BOOKING_EXPIRY_INTERVAL_MS` to 60000, and
`BOOKING_EXPIRY_BATCH_SIZE` to 100 (clamped to 1–1000). Any successful payment or
unresolved managed VNPay attempt prevents expiry; an expired payment link is not proof
of non-payment.

### Auth and CORS

| Variable | Purpose | Required? | Example placeholder |
|---|---|---|---|
| `JWT_SECRET` | HMAC key for access tokens; **must be at least 32 bytes** or startup fails | **Yes** | `change-me-to-a-random-32-byte-secret` |
| `APP_COOKIE_SECURE` | Mark the refresh cookie `Secure` (HTTPS) | No (default `false`) | `false` |
| `APP_CORS_ALLOWED_ORIGINS` | Comma-separated exact frontend origins | No (default `http://localhost:3000`) | `http://localhost:3000` |
| `GOOGLE_CLIENT_ID` | Google ID-token audience; blank disables Google sign-in | No (blank) | `change-me.apps.googleusercontent.com` |
| `APP_FRONTEND_URL` | Frontend origin used in email links | No (default `http://localhost:3000`) | `http://localhost:3000` |
| `APP_TRUST_PROXY` | Trust `X-Forwarded-*` for client IP / rate limits | No (default `false`) | `false` |

### Mail / SMTP

The `SPRING_MAIL_*` names take precedence; the shorter `MAIL_*` names are supported aliases
(`${SPRING_MAIL_HOST:${MAIL_HOST:}}`). If `SPRING_MAIL_HOST` and `MAIL_HOST` are both blank,
email sending is skipped safely instead of hanging startup.

| Variable | Purpose | Required? | Example placeholder |
|---|---|---|---|
| `SPRING_MAIL_HOST` / `MAIL_HOST` | SMTP host | No (blank disables sending) | `smtp.example.com` |
| `SPRING_MAIL_PORT` / `MAIL_PORT` | SMTP port | No (default `587`) | `587` |
| `SPRING_MAIL_USERNAME` / `MAIL_USERNAME` | SMTP user | No (blank) | `change-me@example.com` |
| `SPRING_MAIL_PASSWORD` / `MAIL_PASSWORD` | SMTP password / app password | No (blank) | `change-me` |
| `SPRING_MAIL_SMTP_AUTH` / `MAIL_SMTP_AUTH` | SMTP AUTH | No (default `true`) | `true` |
| `SPRING_MAIL_SMTP_STARTTLS` / `MAIL_SMTP_STARTTLS` | STARTTLS | No (default `true`) | `true` |
| `SPRING_MAIL_SMTP_CONNECTIONTIMEOUT` | Connect timeout (ms) | No (default `5000`) | `5000` |
| `SPRING_MAIL_SMTP_TIMEOUT` | Read timeout (ms) | No (default `5000`) | `5000` |
| `SPRING_MAIL_SMTP_WRITETIMEOUT` | Write timeout (ms) | No (default `5000`) | `5000` |
| `MAIL_FROM` | From address | No (default `no-reply@tour.local`) | `no-reply@example.com` |

### Payments

| Variable | Purpose | Required? | Example placeholder |
|---|---|---|---|
| `PAYMENT_CALLBACK_SECRET` | HMAC-SHA256 secret for signed payment callbacks | No (blank fails callbacks closed) | `change-me` |
| `PAYMENT_MOCK_ENABLED` | Enable the owner-only demo card endpoint | No (default `false`) | `false` |
| `VNPAY_TMN_CODE` | VNPay merchant code | No (blank fails VNPay closed) | `change-me` |
| `VNPAY_HASH_SECRET` | VNPay HMAC secret | No (blank) | `change-me` |
| `VNPAY_PAY_URL` | VNPay payment page URL | No (blank) | `https://sandbox.vnpayment.vn/paymentv2/vpcpay.html` |
| `VNPAY_RETURN_URL` | Browser return URL (frontend) | No (blank) | `http://localhost:3000/payment/vnpay-return` |
| `VNPAY_IPN_TOKEN` | URL-safe token for the IPN route | No (blank) | `change-me-to-a-random-url-safe-token` |

Some settings have no environment placeholder (defaults are in `application.properties` and can be
overridden with Spring properties): `app.jwt.access-token-ttl` (`PT15M`),
`app.auth.refresh-token-ttl` (`P7D`), `app.auth.password-reset-token-ttl` (`PT30M`),
`app.auth.email-verification-token-ttl` (`P2D`), `app.admin.list.max-page-size` (`50`).

## Run

```bash
cd tour
./mvnw spring-boot:run          # Windows: .\mvnw.cmd spring-boot:run
```

The API listens on port 8080. Flyway runs at startup:

- `db/callback/beforeMigrate.sql` creates the two bootstrap tables (`account_roles`, `accounts`).
- `db/migration/V1`–`V9` create the rest of the schema; V10 idempotently seeds the three roles.
- `baseline-on-migrate=true` with `baseline-version=0` keeps pre-Flyway databases working.

Never edit an applied migration; add the next unused version after V10. `db/quanlybantour_booking_floor.sql` is a
reference schema + seed, **not** a migration — do not apply it on top of a Flyway database.

### Seed roles and dev data

`V10__seed_account_roles.sql` inserts missing `ROLE_USER`, `ROLE_ADMIN` and `ROLE_STAFF` rows,
preserving existing IDs. The optional `db/seed/dev_seed.sql` already contains a staff demo
account and is run manually with `psql`, not by Flyway. Use a disposable development database only:

```bash
psql -U postgres -d tour -f src/main/resources/db/seed/dev_seed.sql
```

**Dev-only credentials** (login accepts username, not email; never use in production):

| Username | Email | Password | Role / landing page |
|---|---|---|---|
| `demo_admin` | `admin@example.com` | `demo1234` | `ROLE_ADMIN` → `/admin` |
| `demo_staff` | `staff@example.com` | `demo1234` | `ROLE_STAFF` → `/admin/bookings` |
| `demo_user1` … `demo_user3` | `demo1@example.com` … `demo3@example.com` | `demo1234` | `ROLE_USER` → existing customer flow |

Re-running the seed is guarded by `WHERE NOT EXISTS` / `ON CONFLICT` checks.
The existing seed accounts were not changed for staff authorization.

### Role model

Customers retain owner-scoped booking/profile/VNPay/invoice access. Staff can view and operate
bookings (confirm/complete/cancel unpaid PENDING), record successful CASH payments, view payments
and reconcile pending managed VNPay, read customers, view/print invoices and read departures/
passengers. Only admins manage accounts/roles, promotions, tours/departures/catalog, cancel
departures, issue refunds, access dashboard/reports, or cancel PAID bookings where implemented.
See the [full access matrix](../README.md#role-model).

`SecurityConfig` opens only explicit staff method/path pairs; unlisted `/api/admin/**` paths
stay admin-only. Staff uses dedicated lifecycle POSTs, not generic booking status PUT.
Existing last-admin locking remains; self-demotion/disable/delete and admin-role rename/delete
are rejected with 409. Admin Accounts can assign the seeded Staff role to another account.

### Redis (optional)

The read cache is on by default. Either run Redis on `localhost:6379`, point
`SPRING_DATA_REDIS_URL` at an existing instance, or disable the cache with
`SPRING_CACHE_TYPE=none`. `Dockerfile.redis` contains a small standalone Redis image example
(port 6380 in its comments); credentials are supplied at runtime, never baked into the image.

### What Redis caches, and what it never caches

Only stable public content is cached, in region `tours` with keys
`v2:catalog:[id,...]` and `v2:detail:<id>` (default full key `tour:tours::v2:detail:1`).
Tour name, description, duration, images, accommodation/guide/destination/vehicle labels and
relation IDs can be warm. PostgreSQL remains the source of truth for catalog membership,
ordering, totals, page metadata, price/date/seats/departure counts, visibility and every
departure field. Bookings, payments, refunds, auth and admin reads are never cached.
A cache get/put/serialization failure logs a warning and falls back to PostgreSQL; a PostgreSQL
failure is never masked by an older availability response.

Default TTL is `PT10M`, configurable with `SPRING_CACHE_TTL`; prefix is `tour:`. With
`SPRING_CACHE_TYPE=none`, the same loaders run uncached. Auth rate limits stay in JVM memory
(`FixedWindowRateLimiter`), so they are per-process and reset on restart; they are not shared
through Redis. Content invalidation happens after a successful application write commit; a
concurrent older read, a failed Redis clear or a direct SQL edit can leave briefly stale content
until the TTL expires. Availability is a fresh database observation, not a seat reservation.
Do not treat cached content as a consistency guarantee across processes.

The running application continues to use the configured Supabase PostgreSQL through
`SPRING_DATASOURCE_*` (or the optional `.env`); these cache changes do not alter that connection.
Tests must **not** use that shared database. Redis Cloud currently has TLS and CIDR restrictions
disabled, which is demo-only: secure transport and access restrictions before production.
Never put a real connection string, password or token in this README.

### RabbitMQ foundation (optional)

RabbitMQ is **disabled by default**, even when `RABBITMQ_URL` is present. Enable it with
`RABBITMQ_ENABLED=true` and supply the CloudAMQP **AMQPS** URI in `RABBITMQ_URL` through
the environment or the existing local configuration mechanism. Example placeholder only:

```properties
RABBITMQ_ENABLED=false
RABBITMQ_URL=amqps://change-me-user:change-me-password@broker.example.invalid:5671/change-me-vhost
```

Percent-encode reserved characters in credentials and the vhost (`%2f` for `/`).
Plain `amqp://`, query parameters and fragments are rejected. TLS uses the JVM CA trust
store with hostname verification; never use trust-all certificates or disable hostname checks.
If a private CA is needed, install it in a dedicated JVM trust store rather than bypassing checks.
The AMQP auto-configuration fallback is excluded, so disabled mode creates no RabbitMQ
connection factory, admin, template, publisher or listener infrastructure.

The enabled configuration defines these durable, non-auto-delete resources:

| Resource | Name | Routing |
|---|---|---|
| Direct exchange | `tour.notifications` | `email` → email queue |
| Email queue | `tour.notifications.email` | Rejected messages → dead exchange with `email.dead` |
| Direct dead-letter exchange | `tour.notifications.dead` | `email.dead` → DLQ |
| Dead-letter queue | `tour.notifications.email.dead` | No automatic replay |

`JsonMessagePublisher.publish(routingKey, payload)` sends persistent UTF-8 JSON with a
message ID, mandatory routing and correlated publisher confirms. It waits up to 5 seconds
for a confirm (in addition to connection/send time). Nacks, returned messages and timeouts
throw `AmqpException`. It sends **once**: an uncertain outcome must not trigger a blind
republish. Connection, TLS handshake and channel RPC timeouts are 5 seconds.

For a future handler, construct `JsonMessageConsumer<T>` with a fixed payload class and
`Consumer<T>`, then attach it as the raw message listener of a container created by
`notificationListenerContainerFactory`. That factory uses AUTO acknowledgments, prefetch 10,
one consumer, at most **3 handler attempts** (initial attempt plus 2 retries, backoff
250/500 ms), and rejection without requeue after exhaustion. The queue's DLX routes rejected
messages to the DLQ. Malformed/non-JSON/null payloads fail closed; no sender-supplied Java
type headers are trusted. Future handlers must validate their domain payloads and be idempotent.

MQ2 records booking-created, fully-paid, confirmed, cancelled and expired business emails
in PostgreSQL in the business transaction. Departure cancellation records a cancellation for
each affected booking; departure date changes are also queued.
Registration and password-related emails still use the existing SMTP path.
When RabbitMQ is disabled, business email outbox entries remain pending; there is no legacy
fallback or double-send. Enable RabbitMQ to relay them; configure SMTP before enabling the
consumer. `RABBITMQ_OUTBOX_POLL_MS` defaults to 10000 ms. Messages contain only a version
and event ID, not email addresses or bodies. Declaration is lazy on broker connection.
Do not treat publisher confirmation as proof an email was delivered. Classic-queue dead-lettering
and broker outages are not an exactly-once guarantee; automatic DLQ replay is not implemented.

Broker-free focused verification (does not import `.env` or start a database context):

```powershell
.\mvnw.cmd "-Dtest=RabbitFoundationTest" "-Dspring.config.import=" test
```

See [MQ1 results and manual connection verification](../docs/admin/task-mq1-result.md).
See [MQ2 results and recovery notes](../docs/admin/task-mq2-result.md) for outbox operation.

## Tests

```bash
cd tour
./mvnw test                                                      # full suite
./mvnw "-Dtest=!*IntegrationTests,!TourApplicationTests" test    # no database needed
./mvnw -Dtest=TourServiceTest test                               # one class
./mvnw -Dtest=TourServiceTest#someMethod test                    # one method

# Windows
.\mvnw.cmd test
.\mvnw.cmd "-Dtest=!*IntegrationTests,!TourApplicationTests" test
```

- `@WebMvcTest` / Mockito tests cover controllers, security, services and config.
- `*IntegrationTests` and `TourApplicationTests` are `@SpringBootTest` classes and need a running
  PostgreSQL. They use the configured datasource and let Flyway + Hibernate validation run.
- There is no H2 or Testcontainers setup. Do not point the tests at a shared or production
  database; use a disposable local database.

### Verifying the cache changes safely (Windows)

1. Unit-only verification; no live database or Redis required:

   ```powershell
   .\mvnw.cmd "-Dtest=TourContentCacheTest,TourCacheTest,TourServiceTest,TourCacheInvalidatorTest,TourCacheFailureTest,TourContentInvalidationTest,CacheConfigTest,TourControllerTest,FixedWindowRateLimiterTest,RateLimitFilterTest,TourCacheDatabaseGuardTest" test
   ```

   The focused failure-context class uses production `CacheConfig` with a throwing cache and a
   no-op cache manager in separate contexts. Run it explicitly with:

   ```powershell
   .\mvnw.cmd "-Dtest=TourCacheFailureTest" test
   ```

2. Guarded database-backed regression class. Set all three `TOUR_CACHE_TEST_DB_*` variables to a
   disposable local database named `tour_cache_test`:

   ```powershell
   $env:TOUR_CACHE_TEST_DB_URL = "jdbc:postgresql://localhost:5432/tour_cache_test"
   $env:TOUR_CACHE_TEST_DB_USERNAME = "<dedicated-user>"
   $env:TOUR_CACHE_TEST_DB_PASSWORD = "<dedicated-password>"
   .\mvnw.cmd "-Dtest=TourCacheIntegrationTests" test
   ```

   The class is disabled unless `TOUR_CACHE_TEST_DB_URL` is set. Its context initializer rejects
   missing credentials, non-loopback hosts, wrong database names, query strings, fragments and
   URL user-info before Flyway or Hibernate connects. Accepted hosts are `localhost`,
   `127.0.0.1` and bracketed IPv6 `[::1]`. Verify the class ran rather than skipped, then stop if
   the dedicated database is unavailable.

   Existing `*IntegrationTests` classes have no such guard. To run them, override the shared
   defaults with the same disposable values (process environment overrides `.env`):

   ```powershell
   $env:SPRING_DATASOURCE_URL = $env:TOUR_CACHE_TEST_DB_URL
   $env:SPRING_DATASOURCE_USERNAME = $env:TOUR_CACHE_TEST_DB_USERNAME
   $env:SPRING_DATASOURCE_PASSWORD = $env:TOUR_CACHE_TEST_DB_PASSWORD
   .\mvnw.cmd "-Dtest=TourSearchIntegrationTests,BookingFlowIntegrationTests,BookingRefundIntegrationTests" test
   ```

   Never run bare `mvn test` against the current shared datasource defaults, and never point
   these tests at Supabase. The integration fixtures commit explicitly and delete only their own
   rows; they do not use a test-wide rollback that would hide `afterCommit` behavior.

3. Real Redis smoke against a separate **local** Redis. Supply the local URL through the process
   environment (no secrets in files), start the backend on the disposable demo database, warm
   `GET /api/tours`, `GET /api/tours/{id}` and `GET /api/tours/{id}/departures`, then inspect only
   `tour:tours::v2:*` keys with `SCAN` (never `KEYS`). Use a one-guest booking then cancellation
   to observe seats 28 → 27 → 28 while the static `v2:detail:<id>` content stays cached; confirm
   no cached departure payload exists. Repeat with `SPRING_CACHE_TYPE=none` and with an
   unreachable Redis address to confirm correct live reads and fail-open behavior. Never stop
   shared Redis or clear its entire database (`FLUSHDB`/`FLUSHALL`).

## Build

```bash
./mvnw package                 # runs the full test suite (needs PostgreSQL)
./mvnw -DskipTests package     # build the jar without tests
java -jar target/tour-0.0.1-SNAPSHOT.jar
```

## API docs

- Swagger UI: <http://localhost:8080/swagger-ui/index.html>
- OpenAPI JSON: <http://localhost:8080/v3/api-docs>
- Machine-readable contract: [`../docs/api-spec.md`](../docs/api-spec.md)
- Health: <http://localhost:8080/actuator/health>

Public GETs are limited to tour reads, the VNPay IPN route plus Swagger/health. Auth `POST`s are
public. Everything else requires a Bearer access token; the admin route matrix defaults to
`ROLE_ADMIN`, with the explicit staff operations allow-list described above.

## Optional integrations

### VNPay Sandbox

The backend implements VNPay PAY 2.1.0 with HMAC-SHA512, a 15-minute payment window, browser
return verification, IPN handling and QueryDr reconciliation. Set:

- `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET` — Sandbox merchant credentials (backend only).
- `VNPAY_PAY_URL` — exactly `https://sandbox.vnpayment.vn/paymentv2/vpcpay.html`.
- `VNPAY_RETURN_URL` — the frontend return page, e.g.
  `http://localhost:3000/payment/vnpay-return`.
- `VNPAY_IPN_TOKEN` — a random URL-safe token; register
  `https://<backend-host>/api/payments/vnpay/ipn/<token>` with VNPay. The IPN needs a public HTTPS
  URL, so it cannot reach localhost.

Blank VNPay settings fail closed. The frontend disables the VNPay checkout option under
`next dev` (to keep signed return parameters out of the development logger), so test it with a
production frontend build. The gated demo card endpoint (`PAYMENT_MOCK_ENABLED`) is separate and
off by default.

### Google sign-in

Set the same Google OAuth **client ID** on both sides:

- backend: `GOOGLE_CLIENT_ID`;
- frontend: `NEXT_PUBLIC_GOOGLE_CLIENT_ID` (see `fe-tour/.env.example`).

Add the frontend origin to the Google Cloud console's **Authorized JavaScript origins**. This uses
the Google Identity Services ID-token flow: no client secret, redirect URI or Spring OAuth2 client
is involved. Blank values hide the button and make `POST /api/auth/google` return `503`.

### Demo accounts

Seeded logins for `ROLE_USER`, `ROLE_STAFF` and `ROLE_ADMIN` are listed in
[`../docs/demo-accounts.md`](../docs/demo-accounts.md).

### SMTP / email

Set the `SPRING_MAIL_*` values (or the `MAIL_*` aliases) and `MAIL_FROM`. Email is sent
asynchronously after the database transaction commits, with UTF-8 encoding and 5-second timeouts.
Blank host/user values leave mail disabled; verification, reset and booking emails are then skipped
rather than blocking the request.
