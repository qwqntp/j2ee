# Verification, Residual Hardening & Feature Audit — Design (2026-12-02)

## Intent and why

The 28/11 feature audit (`docs/feature-audit-2026-11-28.md`) is stale: most of its gaps were closed by commits `07bcbe2` (security hardening) and `33b8b1d` (audited product/security gaps), but the checks that need real services were never run, three residual security/config items remain, and the remediation plan still has unchecked steps. The human partner wants those checks executed as far as the environment permits, the residuals fixed, and a new dated audit that accurately separates **verified**, **closed by code**, and **blocked**.

## Goals

1. **G1 — Production migration and verification:** connect with `psql` to the live Supabase database from `tour/.env`, record a read-only preflight (Flyway history/current schema), then apply pending migrations **V12–V14** through the project's normal Flyway-on-startup mechanism and verify RLS/grants, `VOID`, `audit_log` and `token_version` with read-only SQL. The human partner explicitly authorised applying V12–V14 to production and explicitly did **not** authorise running the integration suite against production.
2. **G2 — Browser checks (read-only scope):** open public pages through a local frontend pointed at the production backend for read-only catalogue/tour-detail rendering and console checks; investigate the “instant navigation” warning. Authenticated write flows are **Blocked** because they would write to production, which was not authorised.
3. **G3 — Residual security/config fixes:** (a) increment `tokenVersion` on profile email change so stale access JWTs stop working; (b) approve and verify the already-implemented Redis-backed rate limiter with a disposable namespace. Recon confirmed full Swagger disabling is already in place (`application.properties:39-41` binds `springdoc.*` flags; `SecurityConfigTest.SwaggerDisabled` asserts 401 anonymous and 404 authenticated) — it needs live confirmation, not a code change.
4. **G4 — Audit update:** create `docs/feature-audit-2026-12-02.md`, add a superseded pointer to the 28/11 audit, and tick remediation-plan steps only when evidence exists.
5. **G5 — Honest reporting:** every check records exact command, output summary, and status. Supabase-live and VNPay-sandbox checks stay **Blocked** unless credentials are supplied; never mark them passing.

## Non-goals

- No Supabase project changes or live Data API probes (no access).
- No VNPay sandbox transaction (no credentials), no real money movement, no real SMTP provider.
- No Excel export, PDF invoice, or new customer/admin screens — not requested here.
- No commit or push without explicit permission (AGENTS.md rule).
- No destructive use of shared Supabase data; disposable local database only.

## Constraints and decisions from the conversation

- **Chosen approach (updated by human partner):** run the migration and verification directly on the live Supabase production database. Docker/Redis/SMTP local infrastructure is no longer the primary path for DB work; SMTP and VNPay sandbox remain Blocked (no credentials).
- **Redis decision:** approved — Redis-backed limiter with in-memory fallback is the chosen design; verify with an isolated key prefix.
- **Audit location:** new dated file `docs/feature-audit-2026-12-02.md`; the 28/11 file gets a pointer, not a rewrite.
- Docker 29.10.1 and Java 21 are available; browser tabs can be opened; there is no local Postgres/Redis, no Supabase CLI/MCP, no SMTP/VNPay credentials.
- `spring.jpa.hibernate.ddl-auto=validate` and Flyway must remain; V1–V11 are considered applied in production and are never edited; V12/V13 are additive.
- Tests must not point at shared/production databases; use a dedicated local container database and clean up containers/files.

## Approaches

| Approach | Trade-off | Verdict |
|---|---|---|
| A. Disposable local infra (Docker Postgres/Redis/SMTP) | Real evidence without touching production, but the partner asked for production | Superseded |
| B. Wait for external credentials | True live checks, blocks all work | Rejected |
| C. Static verification + docs only | Fast, verifies nothing new | Rejected |
| D. Apply V12–V14 to live Supabase via Flyway, verify read-only | Direct evidence on the real target; irreversible schema change on production; explicitly authorised by the partner | **Chosen** |

## Work breakdown (summary for the plan)

1. **Preflight task:** read `.env` connection details without exposing secrets; use `psql` to record Flyway history and current schema state on production; confirm V12–V14 are the only pending versions.
2. **Migration task:** start the Spring Boot app with `SPRING_CACHE_TYPE=none` so Flyway applies V12/V13/V14 on startup; stop the app once migration succeeds; capture logs. Do not run the integration suite against production.
3. **Read-only verification task:** verify V12/V13/V14 Flyway rows, 22 tables with `relrowsecurity`, grants revoked for `anon`/`authenticated`, `ck_invoice_status` includes `VOID`, `audit_log` table exists, `accounts.token_version` exists; record SQL + output.
4. **SMTP task:** Blocked — no SMTP credentials were provided and the partner did not authorise sending production email. Record exact env/command to run later.
5. **Browser task:** read-only public page checks against the production backend via a local frontend, console inspection, and instant-navigation investigation. Authenticated writes and E2E are Blocked by scope.
6. **Residual hardening task:** `tokenVersion` bump in `ProfileService` + focused test; Redis verification with isolated prefix + plan step update; live Swagger 404 confirmation (no code change expected).
7. **Audit/doc task:** new dated audit with closed/verified/blocked tables; pointer in old audit; tick remediation-plan steps with evidence.

## What “done” means

- Every goal G1–G4 has either passing evidence or an explicit Blocked line with the exact missing credential/access and the command to run later.
- Fresh DB-free backend suite + frontend lint/typecheck/tests/build pass after code changes.
- No new commits unless separately authorized.
