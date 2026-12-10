# Production verification — 2026-12-02

Repository: `j2ee/` (branch `dev`, HEAD `33b8b1d`).
Procedure: `docs/superpowers/plans/2026-12-02-production-verification-and-residuals.md`.
Scope: **Task 1** performed the read-only production preflight only (no migration, write SQL, integration test or commit). **Task 2** applied V12–V14 to the live Supabase database by Flyway during Spring Boot startup; that work and its verification are recorded in the Applied section below. **Task 2b** fixed the pre-existing JPQL constructor-expression defect (the nested `DashboardItem` record's JVM binary name) and achieved a successful, read-only production startup (`Started TourApplication`); this is recorded in the Successful startup section below. Neither task ran integration tests, write flows against production, or committed anything.

Authority note: the human partner authorised applying V12–V14 to the live Supabase database (recorded by Task 2 in Applied below), but did **not** authorise integration tests or any write flow against production. Task 2b was scoped to a read-only startup verification (Flyway validation + Hibernate validation only; no HTTP calls or write flows). This document records evidence only; unrun checks are never marked passing.

## Preflight

All commands run from `j2ee/tour`. The `.env` file was loaded with `set -a; . ./.env; set +a`; credentials were referenced only through environment variable names and were never printed. All statements executed were `SELECT`s.

### Connection note (deviation from the brief's literal command)

The brief's command `psql "$SPRING_DATASOURCE_URL" -Atc ...` fails with exit 2: `psql: error: invalid connection option "jdbc:postgresql://..."`. `SPRING_DATASOURCE_URL` is a Spring JDBC URL, not a libpq connection URI. The executed commands strip the `jdbc:` prefix and supply the username/password through `PGUSER`/`PGPASSWORD` (from `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`). No credentials appear in the commands or output recorded below.

Failed literal attempt (recorded for completeness): 2026-12-02T06:10:41Z, exit 2, error `invalid connection option "jdbc:postgresql://..."`.

### Step 1 — current Flyway history

Command (brief):
```bash
psql "$SPRING_DATASOURCE_URL" -Atc "select version, description, success from flyway_schema_history order by installed_rank"
```

Command actually executed (from `j2ee/tour`):
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select version, description, success from flyway_schema_history order by installed_rank"
```

Timestamp (UTC): 2026-12-02T06:11:15Z
Exit code: 0

Output:
```
0|<< Flyway Baseline >>|t
1|create refresh tokens|t
2|create schema|t
3|unique account email|t
4|normalize tour schema|t
5|booking promotions and traveler contacts|t
6|auth tokens and tour ratings|t
7|add read indexes|t
8|guide overlap guard|t
9|google sign in|t
10|rating moderation|t
11|seed account roles|t
```

Finding: baseline row (version 0) plus versions 1–11 are present, all with `success = t`. Versions **12, 13 and 14 are absent**.

### Step 2 — current schema state

Command (brief):
```bash
psql "$SPRING_DATASOURCE_URL" -Atc "select to_regclass('public.audit_log'), to_regclass('public.accounts'), (select count(*) from information_schema.columns where table_name='accounts' and column_name='token_version')"
```

Command actually executed (from `j2ee/tour`):
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select to_regclass('public.audit_log'), to_regclass('public.accounts'), (select count(*) from information_schema.columns where table_name='accounts' and column_name='token_version')"
```

Timestamp (UTC): 2026-12-02T06:11:25Z (both steps completed between 06:11:15Z and 06:11:25Z)
Exit code: 0

Output (fields in query order: audit_log regclass, accounts regclass, token_version column count):
```
|accounts|0
```

Finding: `to_regclass('public.audit_log')` is NULL — the table does not exist. `public.accounts` exists. `accounts.token_version` column count is 0 — the column does not exist.

Decision: **V12, V13 and V14 are pending; none is already applied.** Task 2 must apply all three and must not reapply any already-applied version. No migration was applied during this preflight.

### Step 3 — current invoice status constraint (interface deliverable)

The brief's `Produces` interface explicitly requires the invoice status constraint state alongside `token_version` and `audit_log`, but its numbered step list gave only two literal commands. To satisfy the interface rather than defer it, a third read-only `SELECT` was added here. No unresolved conflict remains.

Command actually executed (from `j2ee/tour`):
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select conname, pg_get_constraintdef(oid) from pg_constraint where conrelid = 'public.invoices'::regclass and conname = 'ck_invoice_status' and contype = 'c'"
```

Timestamp (UTC): 2026-12-02T06:16:12Z (completed by 06:16:18Z)
Exit code: 0

Output (fields: constraint name, constraint definition):
```
ck_invoice_status|CHECK (((status)::text = ANY ((ARRAY['PAID'::character varying, 'UNPAID'::character varying])::text[])))
```

Finding: `public.invoices.ck_invoice_status` is present and permits only `PAID` and `UNPAID`; `VOID` is not allowed. This is the pre-migration state. It corroborates the Flyway history: V12 (which drops and recreates this CHECK with `VOID`) has not run, and V13/V14 are pending too. No migration or write SQL was executed in this preflight.

## Applied

Authority: the human partner explicitly authorised applying **exactly V12, V13 and V14** to the live
Supabase production database. No integration test, write flow, commit or push was performed in this task.

### Connection adaptation (identical to Preflight)

The brief's literal `psql "$SPRING_DATASOURCE_URL" ...` command was not used because
`SPRING_DATASOURCE_URL` is a JDBC URL. All psql commands below use the adaptation proven in Task 1:
`PGURL="${SPRING_DATASOURCE_URL#jdbc:}"` with `PGUSER`/`PGPASSWORD` from
`SPRING_DATASOURCE_USERNAME`/`SPRING_DATASOURCE_PASSWORD`. Credentials are referenced by variable
name only and never appear in commands or recorded output.

### A0 ownership / ALTER-privilege preflight (run BEFORE starting the app)

The documented A0 query was attempted verbatim first:

Command (from `j2ee/tour`, SQL from `docs/security/supabase-rls-verification.md` A0, pasted literally):
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "
SELECT c.relname AS tablename,
       pg_get_userbyid(c.relowner) AS owner_role,
       current_user AS migration_role,
       (pg_get_userbyid(c.relowner) = current_user) AS is_owner,
       has_table_privilege(c.oid, 'ALTER') AS can_alter,
       c.relrowsecurity AS rls_enabled
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'accounts', 'account_roles', 'accommodations', 'travel_vehicles', 'tour_guides',
      'tourist_destinations', 'promotions', 'tours', 'tour_images', 'tour_destinations',
      'tour_vehicles', 'invoices', 'invoice_promotions', 'customers', 'tour_departures',
      'bookings', 'travelers', 'payments', 'refunds', 'refresh_tokens', 'auth_tokens',
      'tour_ratings'
  )
ORDER BY c.relname;"
```

Timestamp (UTC): 2026-12-02T06:26:29Z
Exit code (psql): 1
Output: `ERROR:  unrecognized privilege type: "ALTER"`

Finding: the documented query is not valid PostgreSQL — `has_table_privilege(c.oid, 'ALTER')` does
not accept `ALTER` as a privilege type. This was a query defect, not a privileges failure. To satisfy
the mandatory preflight, the same read-only question was re-asked with a valid equivalent expression:
ALTER capability = table owner OR superuser OR member of the owning role. No write SQL was involved.

Command actually executed (from `j2ee/tour`):
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "
SELECT c.relname AS tablename,
       pg_get_userbyid(c.relowner) AS owner_role,
       current_user AS migration_role,
       (pg_get_userbyid(c.relowner) = current_user) AS is_owner,
       (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) AS is_superuser,
       pg_has_role(current_user, c.relowner, 'USAGE') AS is_owner_member,
       ((pg_get_userbyid(c.relowner) = current_user)
        OR (SELECT rolsuper FROM pg_roles WHERE rolname = current_user)
        OR pg_has_role(current_user, c.relowner, 'USAGE')) AS can_alter,
       c.relrowsecurity AS rls_enabled
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p')
  AND c.relname IN (
      'accounts', 'account_roles', 'accommodations', 'travel_vehicles', 'tour_guides',
      'tourist_destinations', 'promotions', 'tours', 'tour_images', 'tour_destinations',
      'tour_vehicles', 'invoices', 'invoice_promotions', 'customers', 'tour_departures',
      'bookings', 'travelers', 'payments', 'refunds', 'refresh_tokens', 'auth_tokens',
      'tour_ratings'
  )
ORDER BY c.relname"
```

Timestamp (UTC): 2026-12-02T06:26:42Z
Exit code: 0

Output — 22 rows, fields in order
`tablename|owner_role|migration_role|is_owner|is_superuser|is_owner_member|can_alter|rls_enabled`:
```
accommodations|postgres|postgres|t|f|t|t|t
account_roles|postgres|postgres|t|f|t|t|t
accounts|postgres|postgres|t|f|t|t|t
auth_tokens|postgres|postgres|t|f|t|t|t
bookings|postgres|postgres|t|f|t|t|t
customers|postgres|postgres|t|f|t|t|t
invoice_promotions|postgres|postgres|t|f|t|t|t
invoices|postgres|postgres|t|f|t|t|t
payments|postgres|postgres|t|f|t|t|t
promotions|postgres|postgres|t|f|t|t|t
refresh_tokens|postgres|postgres|t|f|t|t|t
refunds|postgres|postgres|t|f|t|t|t
tour_departures|postgres|postgres|t|f|t|t|t
tour_destinations|postgres|postgres|t|f|t|t|t
tour_guides|postgres|postgres|t|f|t|t|t
tour_images|postgres|postgres|t|f|t|t|t
tour_ratings|postgres|postgres|t|f|t|t|t
tour_vehicles|postgres|postgres|t|f|t|t|t
tourist_destinations|postgres|postgres|t|f|t|t|t
tours|postgres|postgres|t|f|t|t|t
travel_vehicles|postgres|postgres|t|f|t|t|t
travelers|postgres|postgres|t|f|t|t|t
```

Finding: **A0 PASS.** All 22 target tables (including baseline `accounts` and `account_roles`) are
owned by the migration role `postgres`; `can_alter = t` for every row. No ownership transfer, grant or
SECURITY DEFINER workaround was used or needed. Notable pre-existing observation: `rls_enabled = t`
on all 22 tables before V12 ran (Flyway history had only versions 0–11). This was observed, not changed
by this task; it is left to the post-migration verification (Task 3) to interpret.

### Step 1 — Flyway startup (core command, from `j2ee/tour`)

Core command, verbatim per brief (wrapped only by `setsid env ... > logfile 2>&1 &` so the process
could be started, monitored and stopped deterministically):
```bash
SPRING_CACHE_TYPE=none SERVER_PORT=0 ./mvnw spring-boot:run
```
`SPRING_FLYWAY_ENABLED=true` was already set in `.env`; no prod profile was active, so the
cookie-secure fail-fast did not fire. `SERVER_PORT=0` selected an ephemeral port. The Spring Boot
config imports `optional:file:.env[.properties]`, so the production datasource was loaded automatically.

**Attempt 1** — 2026-12-02T06:27:25Z → 06:29:22Z; log `/tmp/opencode/v12-v14-startup.log`.
No migration ran. Verbatim error (host redacted):
```
2026-12-02T13:28:50.316+07:00 WARN  ... HikariPool-1 - Default transaction isolation level detection failed (An I/O error occurred while sending to the backend.).
Caused by: org.flywaydb.core.internal.exception.sqlExceptions.FlywaySqlUnableToConnectToDbException: Unable to obtain connection from database: This connection has been closed.
SQL State  : 08003
Message    : This connection has been closed.
[ERROR] BUILD FAILURE
```
Exit code of the startup command: 1. Follow-up read-only check at 06:29:39Z confirmed the database was
unchanged (no V12/V13/V14 history rows, no `audit_log`, `token_version` column count 0). Because this
was a connection failure **before** any migration ran (not a failed migration), one controlled retry was
performed after confirming reachability with psql; it was not a blind retry of a failed migration.

**Attempt 2 (migrations applied)** — 2026-12-02T06:30:07Z → 06:32:13Z;
log `/tmp/opencode/v12-v14-startup-retry.log`. Key Flyway lines (verbatim; JDBC host redacted here):
```
2026-12-02T13:31:00.977+07:00 INFO  HikariPool-1 - Start completed.
2026-12-02T13:31:01.218+07:00 INFO  Database: jdbc:postgresql://<supabase-host>:5432/postgres?sslmode=require (PostgreSQL 17.11)
2026-12-02T13:31:07.143+07:00 INFO  Successfully validated 15 migrations (execution time 00:02.095s)
2026-12-02T13:31:14.151+07:00 INFO  Executing SQL callback: beforeMigrate -
2026-12-02T13:31:14.380+07:00 WARN  DB: relation "account_roles" already exists, skipping (SQL State: 42P07 - Error Code: 0)
2026-12-02T13:31:14.595+07:00 WARN  DB: relation "accounts" already exists, skipping (SQL State: 42P07 - Error Code: 0)
2026-12-02T13:31:19.580+07:00 INFO  Current version of schema "public": 11
2026-12-02T13:31:20.830+07:00 INFO  Migrating schema "public" to version "12 - security hardening"
2026-12-02T13:31:58.194+07:00 INFO  Migrating schema "public" to version "13 - audit log"
2026-12-02T13:32:11.300+07:00 INFO  Migrating schema "public" to version "14 - token version"
```
The monitor window expired and the app was stopped at 06:32:13Z, about 2 seconds after V14 began, so the
literal line `Started TourApplication` was **not** observed in this attempt. Migration success was
therefore established independently by the Flyway-history SELECT in Step 2 below. Two `beforeMigrate`
`relation ... already exists, skipping` warnings are benign `CREATE TABLE IF NOT EXISTS` no-ops from
the pre-Flyway baseline; they are not migration failures. No leftover Java process remained.

**Attempt 3 (post-migration confirmation)** — 2026-12-02T06:33:12Z → 06:36:29Z;
log `/tmp/opencode/v12-v14-final-startup.log`. Recorded because it shows the migrated schema is valid
and that the app's remaining startup failure is unrelated to V12–V14:
```
2026-12-02T13:33:48.736+07:00 INFO  Successfully validated 15 migrations (execution time 00:04.215s)
2026-12-02T13:34:09.916+07:00 INFO  Current version of schema "public": 14
2026-12-02T13:34:11.196+07:00 INFO  Schema "public" is up to date. No migration necessary.
2026-12-02T13:34:55.818+07:00 INFO  Initialized JPA EntityManagerFactory for persistence unit 'default'
2026-12-02T13:36:00.814+07:00 ERROR Application run failed ... Query validation failed for 'select new com.j2ee.tour.dto.response.AdminStatsResponse.DashboardItem(b.bookingId, b.bookingCode, b.bookingTotalAmount, b.bookingStatus, b.bookingCreatedAt) from Booking b where b.bookingCreatedAt between :from and :to order by b.bookingCreatedAt desc, b.bookingId desc'
[ERROR] BUILD FAILURE
```
Hibernate `ddl-auto=validate` passed with the migrated schema (EntityManagerFactory initialised). The
subsequent JPQL constructor-expression validation error in `BookingRepository` / `AdminStatsService` is
a pre-existing application-code defect at HEAD `33b8b1d` (`git diff` shows no modified source files),
not a consequence of V12–V14 and not in scope for this task. It prevents the app from reaching
`Started TourApplication`; this is recorded as a concern, not fixed here. The app had already exited
before the monitor's stop step; no process remained (leftover count 0).

### Historical — Attempt 3 shortfall (superseded; see Successful startup below)

> **Historical record only.** The lines below describe the earlier Task 2 failure and are kept to preserve
the history of that shortfall. They are **not** the current status: Task 2b subsequently achieved
`Started TourApplication` (see the next section).

Brief Step 1 lists `Started TourApplication` as an expected log line. **This was not achieved in Task 2
and is explicitly waived for this task**, for the following reasons:

- The objective of Task 2 was to apply V12–V14 and stop the app once migration succeeded (global
  constraint). In Attempt 2 all three migrations committed successfully; the app was stopped shortly
  after V14's Flyway-history row was written, before it finished booting.
- Attempt 3 showed Flyway validating all 15 migrations, reporting `Current version of schema "public":
  14` / `Schema "public" is up to date. No migration necessary.`, and Hibernate `ddl-auto=validate`
  completing successfully (EntityManagerFactory initialised). The app then failed on a **pre-existing,
  unrelated** JPQL constructor-expression validation error in `BookingRepository` /
  `AdminStatsService` (`AdminStatsResponse.DashboardItem`), which exists at HEAD `33b8b1d` with no
  modified source files.
- **Flyway history is authoritative for migration success**: versions 12, 13 and 14 are present with
  `success = t`, zero failed rows, and the post-migration schema state matches the migrations (see
  Step 2 and Post-migration schema state below). A fully started application is not required to establish
  that V12–V14 committed.

Waiver scope (historical): a successful production startup was pending a separate JPQL fix task; that
fix and the successful startup are now recorded in the next section. This Task 2 round did not retry
production startup, did not change Java code, and did not run any test suite.

### Successful startup (Task 2b) — `Started TourApplication` achieved

This section supersedes the historical shortfall above. After fixing the pre-existing JPQL
constructor-expression defect (the nested record's JVM binary name `AdminStatsResponse$DashboardItem`),
the application started cleanly against the production database in read-only mode.

Source fix (no migration edits):
- `tour/src/main/java/com/j2ee/tour/repository/BookingRepository.java` — `findRecentBetween` JPQL now uses `AdminStatsResponse$DashboardItem(`.
- `tour/src/main/java/com/j2ee/tour/repository/PaymentRepository.java` — `findFailedBetween` JPQL now uses `AdminStatsResponse$DashboardItem(`.
- New static test `tour/src/test/java/com/j2ee/tour/repository/NestedConstructorQuerySyntaxTest.java` guards both `@Query` values (binary name present, dotted source name absent). It **failed** (2/2 failures) on the old code and **passes** (2/2) after the fix; the projection argument order/types were not changed.
- DB-free suite `./mvnw "-Dtest=!*IntegrationTests,!TourApplicationTests" test`: **806 tests, 0 failures/errors/skipped, BUILD SUCCESS**.

Startup command, verbatim (from `j2ee/tour`; `.env` is loaded by Spring's `optional:file:.env[.properties]` import, so production datasource settings were used; `SPRING_CACHE_TYPE=none` disabled Redis; `SERVER_PORT=0` selected an ephemeral port). It was wrapped by `setsid ... > /tmp/opencode/task-2b-startup.log 2>&1 &` so the process group could be stopped deterministically. No credentials appear in the command; the JDBC host in the app log is redacted in the excerpt below.
```bash
SPRING_CACHE_TYPE=none SERVER_PORT=0 ./mvnw spring-boot:run
```

- Launch timestamp (UTC): **2026-12-02T06:54:18Z**; process-group leader PID 19849 (app JVM PID 20062).
- `Started TourApplication` observed at **2026-12-02T06:55:34Z**; stop at **2026-12-02T06:55:41Z**.
- Startup duration reported by Spring: **59.392 seconds**.

Verbatim key log lines from `/tmp/opencode/task-2b-startup.log`:
```
2026-12-02T13:54:54.581+07:00  INFO 20062 --- [tour] [           main] o.f.core.internal.command.DbValidate     : Successfully validated 15 migrations (execution time 00:05.497s)
2026-12-02T13:55:10.140+07:00  INFO 20062 --- [tour] [           main] o.f.core.internal.command.DbMigrate      : Current version of schema "public": 14
2026-12-02T13:55:11.997+07:00  INFO 20062 --- [tour] [           main] o.f.core.internal.command.DbMigrate      : Schema "public" is up to date. No migration necessary.
2026-12-02T13:55:27.358+07:00  INFO 20062 --- [tour] [           main] j.LocalContainerEntityManagerFactoryBean : Initialized JPA EntityManagerFactory for persistence unit 'default'
2026-12-02T13:55:31.558+07:00  INFO 20062 --- [tour] [           main] com.j2ee.tour.TourApplication            : Started TourApplication in 59.392 seconds (process running for 59.968)
```
Flyway validated all 15 migrations and reported the schema up to date (no migration necessary); Hibernate `ddl-auto=validate` passed (EntityManagerFactory initialised); no `Query validation failed` occurred. Two `relation ... already exists, skipping` `beforeMigrate` warnings are the same benign pre-Flyway baseline no-ops documented in Attempt 2. **Read-only posture:** startup performed Flyway validation + Hibernate validation only — no HTTP calls, no write flows, no integration tests, no manual DDL/DML.

Process cleanup: `kill -TERM -19849` (process group), verified by `kill -0` on PIDs 19849 and 20062 (both **GONE**) and `pgrep -af 'com.j2ee.tour.TourApplication'` / `pgrep -af 'maven.*spring-boot:run'` (both **NONE**). The app log shows graceful shutdown (`Commencing graceful shutdown` / `Graceful shutdown complete`, EntityManagerFactory and Hikari pool closed). **Zero leftover Java processes.**

### Step 2 — Flyway history verification

Command (the brief's form would fail for the JDBC-URL reason documented above; adapted form executed):
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select version, description, success from flyway_schema_history where version in ('12','13','14') order by version"
```

Timestamp (UTC): 2026-12-02T06:32:35Z (re-confirmed 2026-12-02T06:37:28Z after all attempts)
Exit code: 0

Output (fields: version, description, success, installed_on):
```
12|security hardening|t|2026-12-02 06:31:16.532753
13|audit log|t|2026-12-02 06:31:56.825236
14|token version|t|2026-12-02 06:32:09.932508
```

A companion query `select count(*) from flyway_schema_history where success = false` returned `0` at
both 06:32:35Z and 06:37:28Z — no failed migration row exists.

Finding: **PASS.** Versions 12, 13 and 14 are present in Flyway history with `success = t`.

### Post-migration schema state

Command (adapted connection as above), timestamp 2026-12-02T06:32:35Z, exit 0:
```
audit_log|1|CHECK (((status)::text = ANY ((ARRAY['PAID'::character varying, 'UNPAID'::character varying, 'VOID'::character varying])::text[])))
```
Fields: `to_regclass('public.audit_log')`, `accounts.token_version` column count,
`ck_invoice_status` definition. Finding: `audit_log` exists, `token_version` exists, and the invoice
status CHECK now permits `PAID`, `UNPAID`, `VOID` (it permitted only `PAID`/`UNPAID` before this task).
Full RLS/grants verification is Task 3's scope and was not performed here.

### Integrity statement for Applied

- Migrations were applied only by starting the Spring Boot app with
  `SPRING_CACHE_TYPE=none SERVER_PORT=0 ./mvnw spring-boot:run` and letting Flyway run; the app was
  stopped after migration. No `./mvnw test`, integration test, HTTP write flow, or manual DDL/DML was run.
- No migration file was edited (`git diff -- tour/src/main/resources/db/migration` is empty). No
  SECURITY DEFINER workaround, ownership transfer or manual grant was used.
- Credentials were referenced by environment-variable name only; no secret value appears in this file.
  The JDBC host in the app log is redacted above.
- No commits or pushes were made. At the time of Task 2 the only working-tree changes were the
  untracked evidence/plan docs from Task 1 and this task; source files were unmodified. Task 2b later
  changed the two repository source files and added the static test (see Successful startup section).

## Verified

- Application startup: **PASS** (Task 2b, see Successful startup section — `Started TourApplication` observed with Flyway reporting the schema up to date).
- RLS / grants / migrated schema (Task 3): **PASS** — all five brief SELECTs returned the expected results; no mismatch found (details below).

### Task 3 — read-only RLS, grants and migrated-schema verification

All commands run from `j2ee/tour`. Connection adaptation (identical to earlier sections): the brief's literal `psql "$SPRING_DATASOURCE_URL" ...` is invalid for a JDBC URL, so `PGURL="${SPRING_DATASOURCE_URL#jdbc:}"` with `PGUSER`/`PGPASSWORD` from `SPRING_DATASOURCE_USERNAME`/`SPRING_DATASOURCE_PASSWORD` was used. Credentials were referenced by variable name only and never printed. Every statement was a `SELECT`. V12/V13/V14 application and their success rows were established by Task 2 (Applied); this task only reads the resulting state.

#### Step 1 — RLS enabled on all app tables

Command actually executed (from `j2ee/tour`):
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='r' and c.relrowsecurity"
```

Timestamp (UTC): 2026-12-02T07:00:07Z → 07:00:08Z
Exit code: 0
Output: `23`

Finding: **PASS.** 23 ≥ 22. Because the count exceeds the 22 app tables, a read-only follow-up listed the RLS-enabled tables:

Command actually executed (from `j2ee/tour`):
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select c.relname from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='r' and c.relrowsecurity order by c.relname"
```

Timestamp (UTC): 2026-12-02T07:00:27Z → 07:00:30Z, exit code 0.
Output (23 rows): accommodations, account_roles, accounts, auth_tokens, bookings, customers, **flyway_schema_history**, invoice_promotions, invoices, payments, promotions, refresh_tokens, refunds, tour_departures, tour_destinations, tour_guides, tour_images, tour_ratings, tour_vehicles, tourist_destinations, tours, travel_vehicles, travelers.

Finding: the 23rd table is `flyway_schema_history` (Flyway's own metadata table, not an application table). All 22 application tables are RLS-enabled; the extra count is benign. Note (faithful reporting): RLS was already `t` on all 22 app tables before V12 ran — observed in Task 2's A0 preflight — so Task 3 confirms the state but does not attribute the enablement to V12.

#### Step 2 — Data API roles have no grants, and the other schema facts

Four SELECTs, all with the same connection adaptation, all exit code 0:

**2a. Data API role grants (anon / authenticated)**
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select r.rolname, count(*) from pg_roles r join pg_class c on c.relkind='r' join pg_namespace n on n.oid=c.relnamespace and n.nspname='public' where r.rolname in ('anon','authenticated') and has_table_privilege(r.rolname, c.oid, 'SELECT') group by r.rolname"
```
Timestamp (UTC): 2026-12-02T07:00:08Z → 07:00:10Z. Output: **(no rows — empty result)**.
Finding: **PASS.** Neither `anon` nor `authenticated` holds a `SELECT` grant on any `public` table (the brief's "no rows" expectation).

**2b. Invoice status CHECK**
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select pg_get_constraintdef(oid) from pg_constraint where conname='ck_invoice_status'"
```
Timestamp (UTC): 2026-12-02T07:00:10Z → 07:00:12Z.
Output: `CHECK (((status)::text = ANY ((ARRAY['PAID'::character varying, 'UNPAID'::character varying, 'VOID'::character varying])::text[])))`
Finding: **PASS.** CHECK permits `PAID`, `UNPAID`, `VOID`; contains `VOID` (it permitted only `PAID`/`UNPAID` pre-migration).

**2c. audit_log table**
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select to_regclass('public.audit_log') is not null"
```
Timestamp (UTC): 2026-12-02T07:00:12Z → 07:00:15Z. Output: `t`.
Finding: **PASS.** `public.audit_log` exists.

**2d. token_version column**
```bash
set -a; . ./.env; set +a
PGURL="${SPRING_DATASOURCE_URL#jdbc:}"
PGUSER="$SPRING_DATASOURCE_USERNAME" PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$PGURL" -Atc "select count(*) from information_schema.columns where table_name='accounts' and column_name='token_version'"
```
Timestamp (UTC): 2026-12-02T07:00:15Z → 07:00:17Z. Output: `1`.
Finding: **PASS.** `accounts.token_version` exists exactly once.

No mismatch was found in any of the five checks; no corrective SQL was issued.

## Blocked

The following live checks were **not run** (missing access/credential or not authorised against production). Each records what is missing and the command to run later. None is marked passing.

- **Supabase Data API / PostgREST REST probes** (anon/authenticated behaviour over REST, RLS enforcement through the Data API, e.g. `GET /rest/v1/...`): **Blocked** — need the Supabase project URL and `anon`/`service_role` API keys from the Supabase dashboard (not present in `tour/.env`) plus authorisation for live REST reads. Command to run later (keys supplied via env vars, never printed):
  ```bash
  curl -s -o /dev/null -w '%{http_code}\n' \
    -H "apikey: $SUPABASE_ANON_KEY" \
    -H "Authorization: Bearer $SUPABASE_ANON_KEY" \
    "$SUPABASE_URL/rest/v1/accounts?select=accountId&limit=1"
  ```
  Expected with correct RLS/grants: a non-200 (e.g. 401/403) or empty result for anon reads of app tables — never a data leak.

- **SMTP (mail delivery)**: **Blocked** — `tour/.env` carries `SPRING_MAIL_*` (Gmail SMTP) settings, but no live email was sent (would deliver real mail to third parties and is not authorised). Need a safe test recipient and authorisation. Command to run later (against a non-production datasource, mail enabled, credentials via env vars): start the backend with mail enabled and trigger one authorised verification/notification email, e.g. `./mvnw spring-boot:run` with the `SPRING_MAIL_*` env vars set, then inspect the SMTP send log for a single delivery.

- **VNPay sandbox payment callback**: **Blocked** — `tour/.env` has `VNPAY_TMN_CODE`/`VNPAY_HASH_SECRET`/sandbox URLs, but no signed sandbox transaction was created or callback exercised against production (would create payment data). Need sandbox test credentials/authorisation. Command to run later: generate a signed sandbox payment URL and send the gateway return/IPN callback to a locally started backend per VNPay sandbox docs, then verify `PaymentService` dedup by `payment_provider_txn_id`.

- **Authenticated E2E (login → booking → payment → admin writes)**: **Blocked** — explicitly out of scope: the global constraints prohibit any authenticated write flow against production. Need a non-production datasource and test accounts. Command to run later (local/test DB only): `cd j2ee/tour && ./mvnw "-Dtest=*IntegrationTests" test` with a test datasource, or drive the frontend flow at `http://localhost:3000` against a local backend.

## Integrity statement

- All SQL issued directly through psql in this document was read-only (`SELECT` only), including the
  Task 1 preflight, the A0 preflight attempts and the post-migration verification. The failed literal
  command attempts issued no write SQL.
- No `INSERT`, `UPDATE`, `DELETE`, `ALTER` or `DROP` was executed directly by this agent. The only
  schema changes to production were V12, V13 and V14 applied by Flyway during Spring Boot startup as
  recorded in Applied above.
- Credentials are referenced by environment variable name only; no secret value, password or datasource
  username appears in this file. The Flyway JDBC host is redacted in the recorded log lines.
- No commits or pushes were made; no applied migration V1–V11 was edited, and no migration file was modified.

## Task 5 — Redis-backed rate limiter approval and verification

Authority: the human partner explicitly approved Redis as the shared rate-limit backend, retaining the in-memory fallback when Redis is absent or fails. This task used a disposable Docker Redis container only. No production database contact, no integration suite, no commit/push, and no broad Redis clear were performed.

Environment: Docker server `29.10.1`; the `redis:7-alpine` image was already present locally, so no pull was needed. Commands below were run from `j2ee/tour` unless stated. The key prefix is hardcoded in `FixedWindowRateLimiter` as `tour:ratelimit:` (there is no prefix property). Isolation for this run was therefore achieved with a dedicated disposable container plus unique per-run key suffixes (`verify-task5-…`) and SCAN-scoped cleanup of only those keys.

### Step 1 — disposable Redis start

Pre-check, timestamp 2026-12-02T07:13:50Z: `docker ps -a --filter 'name=tour-verify-redis' --format '{{.ID}} {{.Names}} {{.Status}}'` → no output (no pre-existing container).

Command (verbatim per brief):
```bash
docker run -d --rm --name tour-verify-redis -p 6379:6379 redis:7-alpine
```
Timestamps (UTC): 07:13:50Z → 07:13:51Z. Exit code 0.
Output (container id): `572202c7c86cc8f0801e2b439cc1fc5c2516455ffaf00a2b09229ea3f908864a`.

Command: `docker exec tour-verify-redis redis-cli ping`, timestamp 07:13:51Z, exit 0.
Output: `PONG`.

### Step 2 — focused tests and key count

Command (verbatim per brief, from `j2ee/tour`):
```bash
./mvnw "-Dtest=FixedWindowRateLimiterTest,RateLimitFilterTest" test
```
Timestamps (UTC): 07:13:55Z → 07:14:19Z. Exit code 0. Key surefire output:
```
[INFO] Running com.j2ee.tour.security.FixedWindowRateLimiterTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
[INFO] Running com.j2ee.tour.security.RateLimitFilterTest
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 16, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Command (verbatim per brief): `docker exec tour-verify-redis redis-cli --scan --pattern 'tour:ratelimit:*' | wc -l`, timestamp 07:14:43Z.
Output: `0`; companion `docker exec tour-verify-redis redis-cli dbsize` → `0`.

**Honest limitation of the literal brief step:** both named test classes construct `FixedWindowRateLimiter` with the `Clock`-only constructor and never inject a `StringRedisTemplate`, so they exercise the in-memory window, **not** a live Redis connection. The existing `FixedWindowRateLimiterRedisTest` uses a Mockito mock, also not a live server. The zero key count confirms this. Passing those tests alone is therefore **not** evidence of a live shared counter; the following two sub-steps provide that evidence.

### Step 2b — live shared counter (temporary harness, since deleted)

A temporary plain-JUnit harness `FixedWindowRateLimiterLiveRedisVerificationTest` was created under `tour/src/test/java/com/j2ee/tour/security/`, run, and deleted. It used a real `LettuceConnectionFactory` to `127.0.0.1:6379` and a real `StringRedisTemplate`; **no Spring context was loaded**, so no datasource was configured or contacted. Fixed clock `2026-10-26T00:00:30Z` gave minute `29882880`; the key was `tour:ratelimit:29882880:verify-task5-<uuid>|login`.

Assertions and result: key initially absent; calls 1–9 through `instance 1` all returned 0 (allowed); call 10 through `instance 2` returned 0; call 11 through instance 1 returned a positive retry-after; the Redis value was `"11"`; TTL was in `[1, 60]` seconds; a second bucket through instance 2 started at `"1"`. This is direct evidence that two separate limiter instances share one Redis counter and that buckets stay isolated.

Command: `./mvnw "-Dtest=FixedWindowRateLimiterLiveRedisVerificationTest" test`, timestamps 07:15:00Z → 07:15:32Z, exit 0:
```
[INFO] Running com.j2ee.tour.security.FixedWindowRateLimiterLiveRedisVerificationTest
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```
The harness deleted its two exact keys in a `finally` block. Its source and compiled class were removed at 07:16:45Z; `git status --short` confirms no residual harness file.

### Step 2c — direct redis-cli script check and SCAN-scoped cleanup

The production Lua script (INCR, then EXPIRE on first increment) was copied verbatim to `/tmp/opencode/task5-lua.lua` and evaluated against an isolated key.

First attempt, timestamp 07:15:43Z → 07:15:44Z, was a shell-quoting error, not a Redis failure: all 11 `EVAL` calls returned `ERR Error compiling script (new function): user_script:1: unexpected symbol near '\'`; `TTL` was `-2` and `DBSIZE` `0`. No key was created and no state changed.

Corrected attempt, timestamp 07:16:28Z → 07:16:30Z. Key: `tour:ratelimit:29882880:verify-task5-cli-13972|login`.
```
EVAL results (11 sequential calls, exact production Lua script):
1 2 3 4 5 6 7 8 9 10 11
TTL=59
```

The first cleanup pattern `tour:ratelimit:verify-task5-cli-*` matched nothing because the minute segment sits between the prefix and the suffix (07:16:30Z: `SCAN_COUNT_AFTER=1`, `DBSIZE=1`). It was corrected at 07:16:37Z → 07:16:38Z:
```
docker exec tour-verify-redis sh -c "redis-cli --scan --pattern 'tour:ratelimit:*verify-task5-cli-*' | xargs -r redis-cli del"
```
Output: `1` key deleted; `SCAN_COUNT_AFTER=0`, `DBSIZE=0`. No `FLUSHALL`, `FLUSHDB`, or broad deletion was used at any point.

### Step 3 — decision record and container teardown

The Redis decision step (Task 17, Step 1) in `docs/superpowers/plans/2026-12-01-feature-gap-remediation.md` was ticked with a reference to this document. Per the brief, **only** that decision checkbox was changed; Task 17 Step 4 was left unticked even though the underlying verification is recorded here.

Command: `docker stop tour-verify-redis`, timestamps 07:17:23Z → 07:17:24Z, exit 0, output `tour-verify-redis`. At 07:17:28Z, `docker ps -a --filter 'name=tour-verify-redis'` returned no rows (container removed by `--rm`).

### Task 5 integrity statement

- No production database was contacted: no `psql`, no `spring-boot:run`, no `@SpringBootTest`/context load. Both the focused tests and the temporary harness are plain JUnit with no datasource.
- No integration suite was run; only the two focused classes and the temporary real-Redis harness were executed.
- Redis writes were confined to a disposable container and to keys matching `tour:ratelimit:*verify-task5-*`; cleanup used SCAN-scoped deletes only, never a broad clear.
- The temporary harness was deleted (source and compiled class); no source file was changed by this task.
- No commits or pushes were made.

## Task 6 — Read-only browser checks (public pages, console, Swagger status)

Authority: read-only verification only. No integration test, write flow, form submission, login, checkout, payment or admin interaction; no migration, code change, commit or push. Full step-by-step evidence: `.superpowers/sdd/2026-12-02-production-verification-and-residuals/task-6-report.md`. All timestamps UTC.

### Setup and deviations

- Backend, verbatim from `j2ee/tour`: `SPRING_CACHE_TYPE=none SERVER_PORT=8080 ./mvnw spring-boot:run` (`.env` auto-imported). Launched 07:52:25Z via `setsid ... > /tmp/opencode/task6-backend.log 2>&1 < /dev/null &` (PGID 26312, app JVM 26650). `Started TourApplication in 31.914 seconds` at 07:53:30.950Z; Flyway validated 15 migrations, schema up to date. Stopped 07:58:54Z.
- Frontend, verbatim from `j2ee/fe-tour`: `npm run dev`. First launch 07:52:26Z (PGID 26489) stopped after Next.js 16.4.3 printed a security-upgrade nudge ("This command stopped to show the upgrade recommendation. Retry the same command to continue the original task."); port 3000 had no listener. The same command was retried at 07:53:47Z (PGID 26803), ready in 341ms, HTTP 200. The suggested `next upgrade` was not run. Dev log later notes: `⚠ Your version of Next.js is affected by a known security vulnerability. This command is continuing after the upgrade reminder.`
- Installed Next.js is **16.4.3** (`node -p "require('./node_modules/next/package.json').version"`) although `package.json` declares `next: "^16.4.5"`; the earlier investigation doc's "16.4.5" is stale.
- Tool deviation: the brief names `tools.browser`/`tabID`; the available namespace is `tools.browse`/`tab`. Explicit tab ids `task6-home` and `task6-tours` were used. Tabs first opened with `readOnly:true` could not be navigated (`browse blocked Page.navigate: this tab is read-only ...`), so they were reopened without that flag; only read-only actions followed: navigate, snapshot, console read/stop, DOM-read `eval`, and two clicks on public catalogue links (`a[href="/tours"]`, `a[href="/tours/53"]`). No login/register/checkout/payment/admin control was clicked; no form was submitted.

### Step 1 — public pages

Commands: `tools.browse.tabs({action:"new", group:"task6-public", allowedOrigins:["http://localhost:3000"], id:...})`, `tools.browse.console({action:"start", tab})`, `tools.browse.navigate({tab, url, waitUntil:"settle", timeout:60000})`, `tools.browse.snapshot({tab})`, `tools.browse.console({action:"read", tab, clear:false, limit:1000})`.

| Tab | URL | Timestamp | HTTP status | Evidence |
| --- | --- | --- | --- | --- |
| task6-home | `http://localhost:3000/` | 07:54:32Z | **200** | `Hành Trình — Vietnam, unhurried`; hero and live catalogue cards (Seed Tour 1, 30 Dec 2026, ₫6,500,000). |
| task6-tours | `http://localhost:3000/tours` | 07:54:38Z | **200** | `Journeys · Hành Trình`; "64 journeys", 63 destination options, real cards. |
| task6-tours | `http://localhost:3000/tours/53` | 07:55:11Z | **200** | `Journey details · Hành Trình`; Seed Tour 1, 30 Dec 2026 – 3 Jan 2027, ₫6,500,000, 28 seats left. "Reserve ..." link present but not clicked. |
| task6-tours | client link `/tours/53 → /tours` | 07:58:14Z | client navigation | URL confirmed `http://localhost:3000/tours`. |
| task6-home | client link `/ → /tours/53` | 07:58:29Z | client navigation | `wait_for` confirmed `http://localhost:3000/tours/53`. |

Dev log: ` GET / 200 in 1347ms`, ` GET /tours 200 in 4.5s`, ` GET /tours/53 200 in 3.6s`, ` GET /tours 200 in 202ms`.

Console: `errorsOnly:true` reads on both tabs at 07:58:41Z returned `entries: []` — **no console errors and no uncaught errors**. Warnings (verbatim apart from replacing literal backtick quoting with double quotes):

- `Image with src "/images/destination-hoi-an.jpg" has "fill" prop and "sizes" prop of "100vw", but image is not rendered at full viewport width. Please adjust "sizes" to improve page performance. Read more: https://nextjs.org/docs/api-reference/next/image#sizes` — same warning for `destination-nha-trang.jpg`, `destination-lan-ha.jpg`, `destination-sa-pa.jpg` on home, and `story-pho.jpg`, `story-lanterns.jpg`, `story-coast.jpg` after client navigation.
- `Detected "scroll-behavior: smooth" on the <html> element. To disable smooth scrolling during route transitions, add data-scroll-behavior="smooth" to your <html> element. Learn more: https://nextjs.org/docs/messages/missing-data-scroll-behavior` — once per tab during client-side link navigation, mirrored in the dev log as `[browser] Detected ...`.
- Remaining messages were benign: React DevTools info, `[HMR] connected`, `[Fast Refresh] rebuilding/done`.

### Step 2 — Swagger fully disabled

Command, verbatim at 07:54:04Z with default `SWAGGER_ENABLED=false` (`application.properties:39-41`):

```bash
curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/v3/api-docs
```

Output: `401`. Companions: `/swagger-ui/index.html` → `401`; `/api/tours` → `200`. **PASS** (expected 401 or 404, never 200). No code or config change was made; the already-implemented springdoc flags are confirmed.

### Step 3 — "instant navigation"

- `grep -in 'instant navigation' /tmp/opencode/task6-frontend.log /tmp/opencode/task6-frontend-2.log` → exit 1, no matches at 07:58:41Z; `grep -in 'Could not validate that a segment'` → exit 1.
- Browser-console reads with `filter:"instant navigation"` on both tabs → `entries: []`, including after two client-side navigations.
- Installed Next dev bundle contains the diagnostic `Route "<route>": Could not validate that a segment in your UI has instant navigation.` in `fe-tour/node_modules/next/dist/compiled/next-server/app-page-turbo.runtime.dev.js`. `docs/admin/task-next-instant-fix-result.md` records the user-supplied text `Next.js could not validate that a segment in your UI has instant navigation` and states it was not observed at baseline.

**Result: NOT REPRODUCED** on the in-scope public pages, in either the Next dev log or the browser console. Admin routes (where the prior report suspects `AdminGate`) were out of scope and were not opened. No code was changed to chase an unobserved warning.

### Cleanup and integrity

Console captures stopped; tabs closed via `tools.browse.tabs({action:"close", group:"task6-public"})`; `tabs({action:"list"})` then returned `tabs: []`. Both process groups killed at 07:58:54Z; `ss -ltnp` showed no 3000/8080 listeners afterwards. A pre-existing `next-server (v16.4.6)` PID 11477 with no listener was left untouched (not started by this task). No SQL, integration suite, write endpoint, login, form submit, code or migration edit, commit or push. Only this document and the Task 6 report file were written by Task 6.

### Concerns

1. First `npm run dev` is stopped by the Next.js upgrade nudge and needs a retry; the upgrade itself was deliberately not run.
2. Installed Next.js 16.4.3 does not satisfy declared `^16.4.5`; the earlier doc's "16.4.5" is stale.
3. next/image `sizes` warnings and the `scroll-behavior: smooth` warning are cosmetic; no functional page error was observed.
4. "Instant navigation" remains unverified rather than fixed: not reproduced on public pages, and admin routes are outside this read-only scope.
5. Swagger is disabled for anonymous callers but returns **401, not 404**: `/v3/api-docs` and `/swagger-ui/index.html` still resolve behind auth (see Task 6 / Step 2; `/api/tours` returns 200). This is an auth gate, not path removal.

