# Production Verification & Residual Hardening Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Apply pending migrations V12–V14 to the live Supabase production database, record read-only verification evidence, fix the one remaining token-version gap, verify the approved Redis rate limiter, and publish a current dated feature audit.

**Architecture:** Use the project's normal Flyway-on-startup mechanism against the existing Supabase datasource, with Redis caching disabled to avoid unrelated infrastructure. All database inspection after migration is read-only SQL via `psql`. Frontend browser checks use a local frontend against the locally started backend and only public GET routes. Code changes are limited to `ProfileService` and its unit test; documentation records evidence, blocked items, and updated plan status.

**Tech Stack:** Java 21, Spring Boot 4.1.1, Flyway, PostgreSQL/Supabase pooler, Docker Redis, Next.js 16, Vitest, JUnit 5.

**Spec:** `docs/superpowers/specs/2026-12-02-verification-and-residuals-design.md`

## Global Constraints

- Human partner explicitly authorised applying migrations **V12, V13, V14** to production; **did not authorise** running the integration suite or any write flow against production.
- Never print credentials. Read connection details from `tour/.env` via `set -a; . ./.env; set +a`; use `psql "$SPRING_DATASOURCE_URL"` and SELECT only non-sensitive columns.
- Never edit applied Flyway migrations V1–V11. Do not run `./mvnw test` with the production datasource.
- No commits or pushes without explicit permission (AGENTS.md rule).
- Record evidence in `docs/security/production-verification-2026-12-02.md`: exact command, timestamp, result. Never mark an unrun check passing.
- Supabase Auth/Data API live probes, SMTP, and VNPay sandbox are **Blocked** (no access or credentials) — record them as blocked with the command to run later.
- Frontend browser checks are read-only: public catalogue/tour detail pages and console only; no login, booking, payment, or admin writes.

## Review Focus

1. **Migration application on production** — must add only V12/V13/V14, leave V1–V11 untouched, and never expose secrets in logs. Task 2 pins this with a Flyway-history SELECT before/after.
2. **RLS/grants correctness** — 22 tables must have `relrowsecurity = true` and both Data API roles must have no table grants; Task 3 pins this with explicit SQL.
3. **Token-version invalidation after email change** — an existing access JWT must lose non-booking access after the email change; Task 4 pins the increment in `ProfileServiceTest`.
4. **Redis limiter approval/verification** — shared atomic counter must work with an isolated key prefix and no broad key clears; Task 5 pins this with a disposable Redis run.
5. **Audit honesty** — every finding in the new audit must be labelled Closed, Verified, or Blocked with evidence; Task 7 pins this with a checklist cross-reference to the evidence doc.

---

### Task 1: Read-only production preflight

**Files:**
- Create: `docs/security/production-verification-2026-12-02.md` (evidence log, sections Preflight/Applied/Verified/Blocked)

**Interfaces:**
- Consumes: `tour/.env` datasource variables.
- Produces: a preflight section recording the Flyway history versions currently present and the state of `accounts.token_version`, `audit_log`, and invoice status constraint.

- [ ] **Step 1: Connect and record current Flyway state**

Run from `j2ee/tour`:
```bash
set -a; . ./.env; set +a
psql "$SPRING_DATASOURCE_URL" -Atc "select version, description, success from flyway_schema_history order by installed_rank"
```
Expected: exits 0; versions 1–11 (and possibly 12–14) are listed. Paste only this non-sensitive output into the evidence doc's Preflight section.

- [ ] **Step 2: Record current schema state**

Run:
```bash
psql "$SPRING_DATASOURCE_URL" -Atc "select to_regclass('public.audit_log'), to_regclass('public.accounts'), (select count(*) from information_schema.columns where table_name='accounts' and column_name='token_version')"
```
Expected: exits 0; output recorded. Decide from this whether V12–V14 are pending; if any are already applied, do not reapply them and record which.

### Task 2: Apply V12–V14 through Flyway startup

**Files:**
- Modify: `docs/security/production-verification-2026-12-02.md` (Applied section)

**Interfaces:**
- Consumes: preflight result from Task 1.
- Produces: migration log and a confirmed Flyway history containing successful rows for 12, 13 and 14.

- [ ] **Step 1: Start backend against production with cache disabled**

Run from `j2ee/tour` with a 120-second limit:
```bash
SPRING_CACHE_TYPE=none SERVER_PORT=0 ./mvnw spring-boot:run
```
Expected: log lines show Flyway migrating to versions 12, 13, 14 and `Started TourApplication`. If any migration fails, stop immediately, record the error, and do not retry blind.

- [ ] **Step 2: Stop the app and verify history**

After startup, stop the process, then run:
```bash
set -a; . ./.env; set +a
psql "$SPRING_DATASOURCE_URL" -Atc "select version, description, success from flyway_schema_history where version in ('12','13','14') order by version"
```
Expected: three successful rows. Record output. If a version is absent, report failure rather than continuing.

### Task 3: Read-only RLS and schema verification

**Files:**
- Modify: `docs/security/production-verification-2026-12-02.md` (Verified section)

**Interfaces:**
- Consumes: successful migration rows from Task 2.
- Produces: SQL evidence for RLS, grants, invoice CHECK, audit table, token version column.

- [ ] **Step 1: Verify RLS on all app tables**

Run:
```bash
psql "$SPRING_DATASOURCE_URL" -Atc "select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='r' and c.relrowsecurity"
```
Expected: count >= 22. Record the number and the query.

- [ ] **Step 2: Verify Data API roles have no grants and the other schema facts**

Run these four SELECTs and record each output:
```bash
psql "$SPRING_DATASOURCE_URL" -Atc "select r.rolname, count(*) from pg_roles r join pg_class c on c.relkind='r' join pg_namespace n on n.oid=c.relnamespace and n.nspname='public' where r.rolname in ('anon','authenticated') and has_table_privilege(r.rolname, c.oid, 'SELECT') group by r.rolname"
psql "$SPRING_DATASOURCE_URL" -Atc "select pg_get_constraintdef(oid) from pg_constraint where conname='ck_invoice_status'"
psql "$SPRING_DATASOURCE_URL" -Atc "select to_regclass('public.audit_log') is not null"
psql "$SPRING_DATASOURCE_URL" -Atc "select count(*) from information_schema.columns where table_name='accounts' and column_name='token_version'"
```
Expected: no rows for the grant query (or 0 counts), CHECK contains `VOID`, audit table true, token_version count 1. Any mismatch is reported, not silently "fixed" with new SQL.

- [ ] **Step 3: Record blocked live checks**

Append Blocked lines for Supabase Data API REST probes, SMTP, VNPay sandbox, and authenticated E2E, each with the env/credential needed and the command to run later.

### Task 4: Invalidate access tokens on profile email change

**Files:**
- Modify: `tour/src/main/java/com/j2ee/tour/service/ProfileService.java` (emailChanged branch)
- Test: `tour/src/test/java/com/j2ee/tour/service/ProfileServiceTest.java`

**Interfaces:**
- Consumes: `Account.tokenVersion` (Integer, default 0), `AuthPrincipal.tokenVersion` claim checked in `JwtAuthenticationFilter.java:65-66`.
- Produces: email change increments `account.tokenVersion`.

- [ ] **Step 1: Write failing test**

In `ProfileServiceTest`, add a test that calls `updateProfile` with a changed email and asserts the existing `Account` fixture's `getTokenVersion()` increased by 1 (seed the fixture with 3). Name it `emailChangeIncrementsTokenVersion`.

- [ ] **Step 2: Run it to confirm failure**

Run: `./mvnw "-Dtest=ProfileServiceTest#emailChangeIncrementsTokenVersion" test`
Expected: FAIL (assertion mismatch).

- [ ] **Step 3: Implement**

In the `emailChanged` branch of `ProfileService.updateProfile`, after `setEmailVerified(0)`, set `account.setTokenVersion((account.getTokenVersion() == null ? 0 : account.getTokenVersion()) + 1)`. Follow the existing pattern in `AccountService.java:112`.

- [ ] **Step 4: Verify**

Run the focused test, then `./mvnw "-Dtest=!*IntegrationTests,!TourApplicationTests" test` — expected PASS with no new failures.

### Task 5: Approve and verify Redis rate limiting

**Files:**
- Modify: `docs/superpowers/plans/2026-12-01-feature-gap-remediation.md` (Redis decision step only)
- Modify: `docs/security/production-verification-2026-12-02.md` (evidence)

**Interfaces:**
- Consumes: `FixedWindowRateLimiter.acquire(String key, int limit) -> long`, key prefix `tour:ratelimit:`.
- Produces: evidence that two separate limiter instances share a counter via Redis, with isolated keys cleaned by SCAN only.

- [ ] **Step 1: Start disposable Redis**

Run `docker run -d --rm --name tour-verify-redis -p 6379:6379 redis:7-alpine`. Expected: container id printed. Confirm with `docker exec tour-verify-redis redis-cli ping` → PONG.

- [ ] **Step 2: Verify shared counter**

Run the existing rate-limiter unit tests with Redis available and an isolated prefix: `./mvnw "-Dtest=FixedWindowRateLimiterTest,RateLimitFilterTest" test`. Expected: PASS. Then record the Redis key count with `docker exec tour-verify-redis redis-cli --scan --pattern 'tour:ratelimit:*' | wc -l`.

- [ ] **Step 3: Record approval and clean up**

Tick the Redis decision step in the remediation plan with a reference to the evidence doc, and remove the container with `docker stop tour-verify-redis`. No broad Redis clear.

### Task 6: Read-only browser checks

**Files:**
- Modify: `docs/security/production-verification-2026-12-02.md` (browser section)

**Interfaces:**
- Consumes: backend started in Task 2 (or restart with `SPRING_CACHE_TYPE=none`), local frontend `npm run dev`.
- Produces: console/page evidence for public pages and a recorded instant-navigation finding.

- [ ] **Step 1: Open public pages**

Start `npm run dev` in `fe-tour`, open tabs for `http://localhost:3000/` and `http://localhost:3000/tours` using the browser tool, and record HTTP status and console errors. Do not click login, checkout, payment, or admin controls.

- [ ] **Step 2: Confirm Swagger is fully disabled**

Run `curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/v3/api-docs` against the backend started with default `SWAGGER_ENABLED=false`. Expected: 401 or 404, never 200; record the status. This confirms the already-implemented springdoc flags without code changes.

- [ ] **Step 3: Investigate the warning**

Search the Next dev log and browser console for “instant navigation”; record whether it appears and the exact message, or record that it could not be reproduced. Do not change code to chase a warning that is not observed.

### Task 7: Publish the new feature audit

**Files:**
- Create: `docs/feature-audit-2026-12-02.md`
- Modify: `docs/feature-audit-2026-11-28.md` (superseded pointer at top)
- Modify: `docs/superpowers/plans/2026-12-01-feature-gap-remediation.md` (tick only verified steps)

**Interfaces:**
- Consumes: evidence doc, test results from Tasks 4–5, current source state.
- Produces: an audit where every item is Closed, Verified, or Blocked with evidence.

- [ ] **Step 1: Write the new audit**

Use the 28/11 sections as structure. For each item: mark Closed with the commit/implementation that fixed it, Verified with the evidence-doc query/command, or Blocked with the exact missing access. Include a summary table of counts and a clear statement that no integration suite or write flow was run against production.

- [ ] **Step 2: Update pointers and plan checkboxes**

Add a one-line “Superseded by docs/feature-audit-2026-12-02.md” note at the top of the 28/11 file. Tick only remediation-plan steps whose evidence exists; leave all others unchecked with a short Blocked reason.

- [ ] **Step 3: Final verification**

Run `./mvnw "-Dtest=!*IntegrationTests,!TourApplicationTests" test` and `cd ../fe-tour && npm run lint && npx tsc --noEmit && npm test`. Expected: PASS. Run `git diff --check` — expected clean. Do not commit.
