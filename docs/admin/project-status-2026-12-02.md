# Project status snapshot — 2026-12-02

| Item | Where it lives | Status |
|---|---|---|
| Main | `origin/main` = `main` `b6008d6` | Initial Spring skeleton only |
| Integration candidate | `dev` `33b8b1d` | 99 commits ahead, 1 behind main; not merged |
| Current work | `quick-fixes` `272d8b9` + index/worktree | Mixed staged and unstaged changes; not committed |
| Admin, bookings, payments, Redis | Primarily `dev` and other branches | Code exists off main; see inventory |
| Migration risk | `admin-screen`, `feature/redis` | Different V10 migrations collide |
| Environment | Ignored `tour/.env`, `fe-tour/.env.local` | Present; contents not inspected |

## 1. Current branch and working tree

Snapshot before this report was written: `quick-fixes`, at `272d8b9`; no untracked non-ignored files. `A` = staged addition; `M` = unstaged modification. Paths below are relative to the indicated directory.

| Area | Files |
|---|---|
| Backend `tour/` | M `.env.example`, `README.md`, `src/main/java/com/j2ee/tour/controller/InvoiceController.java`, `repository/InvoiceRepository.java`, `security/SecurityConfig.java`, `service/InvoiceService.java`, `src/main/resources/application.properties`; A `src/test/java/com/j2ee/tour/common/OpenApiConfigTest.java`, `repository/InvoiceRepositoryTest.java`, `service/InvoiceServiceTest.java`; M `src/test/java/com/j2ee/tour/security/SecurityConfigTest.java`, `StaffRouteSecurityTest.java`. Java paths after the first are under the same `com/j2ee/tour/` prefix. |
| Frontend `fe-tour/` | M `app/(public)/tours/[id]/page.tsx`, `components/invoice-view.tsx`, `components/site-footer.tsx`, `lib/api.test.ts`, `lib/api.ts`; A `app/api/revalidate/route.ts`, `route.test.ts`, `lib/api-base.ts`, `checkout-copy.ts`, `checkout-copy.test.ts`, `invoice-lookup.ts`, `invoice-lookup.test.ts`, `revalidate-tour-cache.ts`, `revalidate-tour-cache.test.ts`, `revalidation-scope.ts`, `revalidation-scope.test.ts`, `tour-cache.ts`, `tour-cache.test.ts`. The route test is in `app/api/revalidate/`. |
| Docs | A `docs/admin/task-quick-fixes-result.md`; generated task result, review before committing. This report is the sole new output after the snapshot. |
| Migrations / other | No changed or untracked files. No `tour/audit/*` files found in the current workspace. Ignored files are not included in ordinary status. |

The invoice ownership, Swagger, revalidation, tour caching and UI copy changes are intermingled; whether this is intentional is unknown. Ignored `.env` files were detected by name only; no secrets were read.

## 2. Branches

Ahead/behind counts are commits relative to `origin/main` (ahead/behind order); “merged” means ancestor of that ref, not merely similar content. Descriptions summarize commit subjects and merge-base diffs, not independent quality assessments. Dates are commit-local dates.

| Local branch | Tip date / subject | Ahead / behind | Merged? | Contents from history and diff |
|---|---|---:|---|---|
| `main` | 2026-10-31 `j do` | 0 / 0 | yes | Initial Spring skeleton and ignore rules |
| `security/next-16.4.6` | 2026-11-22 `fix: admin UI` | 75 / 1 | no | App, admin workspace, VNPay and UI; 444 files |
| `audit-log` | 2026-11-24 `audit-log phase 0` | 79 / 1 | no | App plus audit helpers and list pagination; 468 files |
| `admin-screen` | 2026-11-25 `feat(admin): role staff` | 90 / 1 | no | Admin screens, staff and departure work; 551 files |
| `booking-integrity` | 2026-11-28 `docs` | 94 / 1 | no | Admin-screen merge, rating and app features; 571 files |
| `quick-fixes` | 2026-11-28 `docs` | 94 / 1 | no | Same committed tip as booking-integrity; separate uncommitted work above |
| `feature/redis` | 2026-11-28 `feature: add redis cloud for caching tours` | 84 / 1 | no | Redis tour content cache, rating and app features; 501 files |
| `dev` | 2026-12-01 `feat: close audited product and security gaps` | 99 / 1 | no | Merges admin and Redis histories, security and feature fixes; 637 files |

| Remote-tracking ref | Tip date / subject | Ahead / behind | Merged? | Contents |
|---|---|---:|---|---|
| `origin/main` | 2026-10-31 `j do` | 0 / 0 | yes | Same as `main` |
| `origin/admin-screen` | 2026-11-25 `feat(admin): role staff` | 90 / 1 | no | Same as local `admin-screen` |
| `origin/audit-log` | 2026-11-24 `audit-log phase 0` | 79 / 1 | no | Same as local `audit-log` |
| `origin/feature/redis` | 2026-11-28 `feature: add redis cloud for caching tours` | 84 / 1 | no | Same as local `feature/redis` |
| `origin/dev`, `origin/dan`, `origin/phat` | 2026-12-01 `feat: close audited product and security gaps` | 99 / 1 | no | All same tip as local `dev` |
| `origin/HEAD` | 2026-12-01 `feat: close audited product and security gaps` | 99 / 1 | no | Symbolic pointer to `origin/dev`, not another branch |

No refs named `admin-screens`, `staff-role`, `fix-departure-perf`, `fix-next-instant`, `departures-modal`, `clean-docs`, or `docs-*` were present. Those topics appear in committed result filenames, not separate present refs. `dev` contains the tips of `admin-screen`, `booking-integrity`/`quick-fixes`, `feature/redis`, and `security/next-16.4.6`; `audit-log` has one commit not in `dev`, while `dev` has 21 not in `audit-log`. Remote-tracking refs may be stale: no fetch was permitted.

## 3. Main history

Only five commits exist on `origin/main`; there are no merge commits. The meaningful contents are from commit diffs, not subject inference.

| Commit | Date | Subject | Change |
|---|---|---|---|
| `b6008d6` | 2026-10-31 | `j do` | Move/modify ignore file |
| `69940e5` | 2026-10-17 | `test` | Add empty `tourModel` and `tourService` classes |
| `0ce0c40` | 2026-10-17 | `Update .gitignore` | Add ignore rule |
| `4c82947` | 2026-10-17 | `init` | Spring application, Maven wrapper and test skeleton |
| `8377789` | 2026-10-17 | `Initial commit` | Attributes file |

## 4. Feature inventory

`origin/main` has only the skeleton above: none of the following features is on main. “ONLY ON BRANCH” identifies an inspected example, not exclusive membership; presence of code does not establish runtime correctness. Unknown is used where absence of a precise implementation was not proven across all history.

| Item | Status and code evidence |
|---|---|
| Admin passengers per departure | ONLY ON BRANCH `dev`: `fe-tour/components/admin-passengers.tsx`, `AdminPassengerController` |
| Admin payments | ONLY ON BRANCH `dev`: `fe-tour/components/admin-payments.tsx`, `AdminPaymentController` |
| Admin customers | ONLY ON BRANCH `dev`: `fe-tour/components/admin-customers.tsx`, `AdminCustomerController` |
| Admin VNPay reconcile | ONLY ON BRANCH `dev`: `AdminVnpayReconcileController` POST `/api/admin/payments/{id}/reconcile` |
| Staff allow-list and V11 role seed | ONLY ON BRANCH `dev`: `SecurityConfig` method/path allow-list and `V11__seed_account_roles.sql`; `admin-screen` uses V10 for the seed |
| Staff departures | ONLY ON BRANCH `dev`: `admin-departures.tsx`, `SecurityConfig` |
| Tour departures modal | ONLY ON BRANCH `dev`: `components/admin/tour-departures-dialog.tsx`, `admin-tours.tsx` |
| Departure fetch graph | ONLY ON BRANCH `dev`: `TourDepartureRepository` `@EntityGraph`; runtime performance unknown |
| Refund UI | ONLY ON BRANCH `dev`: `components/admin-refunds.tsx`; customer refund UI scope unknown |
| Rating UI and moderation | ONLY ON BRANCH `dev`: `components/tour-ratings.tsx`, `admin-ratings.tsx`, `AdminRatingController` |
| Tour image upload | ONLY ON BRANCH `dev`: `AdminUploadController`, `CloudinaryUploadService` |
| Revenue report / CSV | ONLY ON BRANCH `dev`: `AdminReportController` `/revenue-by-tour.csv`, `RevenueReportService` |
| Owner-scoped invoice by booking | ONLY ON BRANCH `dev`: `InvoiceController` `/me/by-booking/{bookingId}`, `InvoiceService.getByBookingMine` |
| `/api/revalidate` and scope | Exact route: unknown in committed branches inspected; staged `quick-fixes` worktree has `fe-tour/app/api/revalidate/route.ts` and scope helpers. `dev` instead has `/api/admin/revalidate`, admin-only, invalidating `tours` and optionally `tour-{id}`. |
| Swagger enable flag | ONLY ON BRANCH `dev`: `SecurityConfig` and `application.properties` use `app.swagger.enabled` / `SWAGGER_ENABLED`, default false |
| Manual payment cap | ONLY ON BRANCH `dev`: `PaymentService` calculates remaining balance and caps successful payments |
| Booking status transition rules | ONLY ON BRANCH `dev`: `BookingService` guards completion, cancellation and refund transitions; completeness unknown |
| `BookingExpiryJob` | NOT STARTED for this named class in inspected branch trees; equivalent behavior elsewhere unknown |
| Redis tour-content cache | ONLY ON BRANCH `feature/redis` and `dev`: `TourContentCache` |
| `tour/Dockerfile`, `fe-tour/Dockerfile` | NOT STARTED for these exact paths in inspected trees; `tour/Dockerfile.redis` exists off main and is not the requested application Dockerfile |
| Docker Compose | NOT STARTED for standard compose filenames in inspected trees; nonstandard filenames unknown |
| CI workflow | ONLY ON BRANCH `dev`: `.github/workflows/ci.yml` |
| Root README, `tour/README`, `.env.example` | ONLY ON BRANCH `dev`: `README.md`, `tour/README.md`, `tour/.env.example`, `fe-tour/.env.example`; example contents not evaluated |
| Spring AI / chatbot | NOT STARTED by named paths and `dev` Maven dependency search; broader equivalent implementation unknown |
| Audit log | ONLY ON BRANCH `dev`: `AuditLogController`, `AuditLogService`, `V13__audit_log.sql`; `audit-log` has separate phase-0 helpers |
| `docs/KNOWN-LIMITATIONS.md` | NOT STARTED at that exact path in inspected branch trees |

## 5. Flyway migrations

Directory: `tour/src/main/resources/db/migration/`. Main has no migration directory. Common set C, present on every listed unmerged branch:

`V1__create_refresh_tokens.sql`, `V2__create_schema.sql`, `V3__unique_account_email.sql`, `V4__normalize_tour_schema.sql`, `V5__booking_promotions_and_traveler_contacts.sql`, `V6__auth_tokens_and_tour_ratings.sql`, `V7__add_read_indexes.sql`, `V8__guide_overlap_guard.sql`, `V9__google_sign_in.sql`.

| Branches | Files in addition to C |
|---|---|
| `security/next-16.4.6`, `audit-log` / `origin/audit-log` | none |
| `admin-screen` / `origin/admin-screen` | `V10__seed_account_roles.sql` |
| `feature/redis` / `origin/feature/redis` | `V10__rating_moderation.sql` |
| `booking-integrity`, `quick-fixes` | `V10__rating_moderation.sql`, `V11__seed_account_roles.sql` |
| `dev`, `origin/dev`, `origin/dan`, `origin/phat` | V10 rating and V11 seed as above; `V12__security_hardening.sql`, `V13__audit_log.sql`, `V14__token_version.sql` |

**Collision:** `admin-screen` V10 seed and `feature/redis` V10 rating use the same Flyway version. `dev` has the seed renumbered V11; existing deployed Flyway histories and checksums are unknown. No duplicate version filenames within the listed `dev` tree.

## 6. Agent result files

All paths below are under `docs/admin/`; names indicate topics, not proof of completion.

| Branch | All matching committed files and described task |
|---|---|
| `main`, `security/next-16.4.6` | none |
| `audit-log` / `origin/audit-log` | `task-audit-log-result.md` (audit log), `task-requirements-audit-result.md` (requirements audit) |
| `feature/redis` / `origin/feature/redis` | `task-admin-screens-result.md` (admin screens), `task-docs-cleanup-result.md` (docs cleanup), `task-requirements-audit-result.md` (requirements audit) |
| `admin-screen` / `origin/admin-screen`, `booking-integrity`, `quick-fixes`, `dev` / `origin/dev` / `origin/dan` / `origin/phat` | `task-admin-screens-result.md` (admin screens), `task-departure-perf-result.md` (departure performance), `task-departures-modal-result.md` (departure modal), `task-docs-cleanup-result.md` (docs cleanup), `task-next-instant-fix-result.md` (next-instant fix), `task-requirements-audit-result.md` (requirements audit), `task-staff-role-result.md` (staff role) |
| Current index only | `task-quick-fixes-result.md` (quick fixes), not committed on `quick-fixes` |

## 7. Merge-conflict forecast

Against each branch's merge-base with `origin/main`, **600 paths** occur in at least two of six distinct local branch comparisons (`security/next-16.4.6`, `audit-log`, `admin-screen`, `booking-integrity`, `feature/redis`, `dev`). Counts by top-level area: `.github` 1, `.gitignore` 1, `DATABASE_FIX_PLAN.md` 1, `docs` 67, `fe-tour` 213, `prices-on-request.md` 1, `README.md` 1, `tasks` 2, `tour` 313. This is shared ancestry/overlap, **not** a prediction that all 600 conflict; a complete per-file list is not included in this size-limited snapshot.

| Highlight | Branch comparisons containing path |
|---|---|
| `tour/src/main/java/com/j2ee/tour/service/BookingService.java`, `PaymentService.java`, `security/SecurityConfig.java` | all six |
| `fe-tour/components/admin-tours.tsx`, `fe-tour/lib/api.ts` | all six |
| `docs/api-spec.md`, `docs/progress.md` | all six |
| root `README.md`, `tour/README.md` | `admin-screen`, `booking-integrity`, `feature/redis`, `dev` |
| `fe-tour/README.md` | all six |
| Corresponding `BookingServiceTest`, `PaymentServiceTest`, `SecurityConfigTest` | all six |

These are mostly additions relative to the early main merge-base. Actual conflict behavior requires a future merge analysis; none was performed. Working-tree changes are outside these committed comparisons.

## 8. Suggestions and not-started list

**Suggested, not executed:** first preserve/review the mixed `quick-fixes` work without discarding it. Evaluate `dev` as the integration candidate against main, including the V10/V11 Flyway deployment history. Then separately compare the one audit-log-only commit with `dev` before deciding whether it adds anything; do not sequentially merge all ancestor branches as if independent. Review uncommitted quick-fixes against current `dev` before any integration. Test and resolve conflicts only with authorization.

**Not started on inspected snapshots, subject to limits:** exact `BookingExpiryJob` class; application Dockerfiles at the two requested paths; conventional Docker Compose file; exact `docs/KNOWN-LIMITATIONS.md`; named Spring AI/chatbot implementation. The exact `/api/revalidate` route exists in the index, not in inspected committed trees; `dev` has the distinct admin route.

## Unknowns and limits of this snapshot

- No builds or tests were run; no current test count or runtime correctness is asserted.
- No fetch, checkout, worktree creation, merge simulation or state-changing Git operation was performed. Remote refs can be stale; Git commit ancestry is not deployed-state evidence.
- Inspection sampled code and searched branch trees; it does not prove no equivalent implementation exists under an unexpected name. Deployment, database migration history, Flyway checksums and production configuration are unknown.
- The conflict section gives all highlighted paths and area counts but not all 600 overlapping paths; overlap is not a proven conflict. Audit-log's unique commit has not been semantically compared with dev's newer audit implementation.
- Ignored environment files were not opened. This report is the sole intentional workspace write; its creation itself changes status after the recorded snapshot.
