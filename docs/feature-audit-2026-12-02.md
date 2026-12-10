# Feature audit — Website bán tour du lịch (bản cập nhật 02/12/2026)

> **Ngày rà soát:** 2026-12-02 (UTC). **Repo:** `j2ee/`, branch `dev`, HEAD `33b8b1d` (`feat: close audited product and security gaps`).
> **Bản trước:** `docs/feature-audit-2026-11-28.md` — giữ nguyên nội dung, chỉ thêm một dòng pointer ở đầu.
> **Nguồn chứng cứ:** `docs/security/production-verification-2026-12-02.md` (viết tắt **EVT** trong toàn file) gồm các mục `Preflight`, `Applied`, `Verified → Task 3`, `Blocked`, `Task 5` và `Task 6`; cùng các báo cáo `.superpowers/sdd/2026-12-02-production-verification-and-residuals/task-{1,2,2b,3,4,5,6}-report.md` (viết tắt **T1**…**T6**).
> **Kế hoạch đối chiếu:** `docs/superpowers/plans/2026-12-01-feature-gap-remediation.md`.

**Ý nghĩa nhãn (mỗi dòng dưới đây chỉ mang một nhãn):**

- **Closed** — vấn đề đã được sửa trong code/docs; nêu commit có sẵn (`07bcbe2` security hardening, `33b8b1d` close audited product and security gaps) hoặc file đã đổi trong working tree của đợt kiểm chứng này. **Closed không có nghĩa là integration test đã chạy.**
- **Verified** — trạng thái được xác nhận bằng đúng lệnh/truy vấn có timestamp và output trong EVT hoặc báo cáo; nêu tên lệnh/truy vấn.
- **Blocked** — thiếu quyền/thông tin xác thực hoặc không được phép chạy; nêu đúng thứ thiếu và lệnh chạy sau.
- **Out of scope** — hạng mục được quyết định giữ ngoài phạm vi (contact/newsletter/i18n, PDF invoice), không phải lỗi đã sửa. Ba nhãn **Closed**/**Verified**/**Blocked** ở trên vẫn giữ nguyên cho các dòng còn lại.

**Tuyên bố phạm vi (đọc trước khi dùng bảng):** Trong đợt kiểm chứng 2026-12-02 **không** chạy integration suite, **không** chạy write flow trên production, **không** gửi email SMTP thật, **không** tạo giao dịch VNPay sandbox, **không** gọi Supabase Data API / PostgREST REST, và **không** chạy authenticated E2E hay audit accessibility. Các suite DB-free (backend 807 tests; frontend 50 file / 275 tests, lint, `npx tsc --noEmit`) là kiểm chứng local, không phải bằng chứng chạy trên production. Không có commit hay push nào trong đợt này; hai commit duy nhất được trích dẫn là `07bcbe2` và `33b8b1d`, đều đã tồn tại trước đợt kiểm chứng.

## 1. Tổng hợp số lượng

| Nguồn mục | Closed | Verified | Blocked | Out of scope | Số dòng |
|---|---:|---:|---:|---:|---:|
| 28/11 §2.2 (khách hàng) | 8 | 0 | 0 | 1 | 9 |
| 28/11 §3.2 (admin) | 9 | 1 | 2 | 1 | 13 dòng (11 finding; #6 và #7 tách đôi) |
| 28/11 §4.2 (bảo mật) | 14 | 0 | 2 | 0 | 16 |
| 12/01 remediation (21 task) | 16 | 4 | 2 | 0 | 22 dòng (task 10 tách đôi) |
| 12/02 residual (phát hiện trong đợt này) | 3 | 0 | 0 | 0 | 3 |
| **Tổng** | **50** | **5** | **6** | **2** | **63** |

## 2. Bằng chứng production/public đã ghi nhận (Verified)

| Kiểm tra | Lệnh / truy vấn chính xác | Kết quả | Vị trí chứng cứ |
|---|---|---|---|
| A0 ownership/ALTER | truy vấn `owner = current_user OR superuser OR pg_has_role(...)` trên 22 bảng | 22 dòng, `can_alter = t` cho mọi bảng; `is_owner = t` | EVT `Applied → A0 ownership / ALTER-privilege preflight` (06:26:42Z, exit 0) |
| V12–V14 applied | `select version, description, success from flyway_schema_history where version in ('12','13','14') order by version` | `12|security hardening|t`, `13|audit log|t`, `14|token version|t`; 0 dòng `success=false` | EVT `Applied → Step 2 — Flyway history verification` (06:32:35Z, re-check 06:37:28Z) |
| RLS | `select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relkind='r' and c.relrowsecurity` | `23` = 22 bảng ứng dụng + `flyway_schema_history` | EVT `Verified → Task 3 / Step 1` (07:00:07Z, exit 0) |
| Không có SELECT grant cho Data API roles | `select r.rolname, count(*) ... where r.rolname in ('anon','authenticated') and has_table_privilege(r.rolname, c.oid, 'SELECT') ...` | không có dòng nào — **no SELECT grants for anon/authenticated** (chỉ kiểm tra SELECT) | EVT `Verified → Task 3 / Step 2a` (07:00:08Z, exit 0) |
| Invoice CHECK gồm `VOID` | `select pg_get_constraintdef(oid) from pg_constraint where conname='ck_invoice_status'` | `CHECK (((status)::text = ANY ((ARRAY['PAID','UNPAID','VOID'])::text[])))` | EVT `Verified → Task 3 / Step 2b` (07:00:10Z) |
| Bảng `audit_log` tồn tại | `select to_regclass('public.audit_log') is not null` | `t` | EVT `Verified → Task 3 / Step 2c` (07:00:12Z) |
| Cột `accounts.token_version` | `select count(*) from information_schema.columns where table_name='accounts' and column_name='token_version'` | `1` | EVT `Verified → Task 3 / Step 2d` (07:00:15Z) |
| App khởi động sau JPQL fix | `SPRING_CACHE_TYPE=none SERVER_PORT=0 ./mvnw spring-boot:run` | `Started TourApplication in 59.392 seconds` (06:55:34Z), 15 migrations validated, Hibernate `ddl-auto=validate` pass, không `Query validation failed` | EVT `Successful startup (Task 2b)`; T2b `§4` |
| Trang public | browser `http://localhost:3000/`, `/tours`, `/tours/53` | HTTP **200** cả ba; `errorsOnly:true` console trả `entries: []` | EVT `Task 6 → Step 1`; T6 `§Step 1` |
| Swagger tắt | `curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/v3/api-docs` | `401` (cũng 401 cho `/swagger-ui/index.html`; `/api/tours` → 200) | EVT `Task 6 → Step 2`; T6 `§Step 2` |
| "Instant navigation" | `grep -in 'instant navigation' /tmp/opencode/task6-frontend*.log` + console filter | exit 1 / `entries: []` — **NOT REPRODUCED** trên trang public | EVT `Task 6 → Step 3`; T6 `§Step 3` |
| Redis shared counter | harness JUnit tạm (2 instance, 1 counter) + `redis-cli EVAL` script production | value `"11"`, TTL 59s, bucket thứ 2 bắt đầu `"1"`; key dọn bằng SCAN | EVT `Task 5 → Step 2b, 2c`; T5 `§Step 2b, 2c` |
| Suite DB-free (local) | `./mvnw "-Dtest=!*IntegrationTests,!TourApplicationTests" test`; `npm run lint && npx tsc --noEmit && npm test` | backend **807 tests, 0 failures/errors/skipped, BUILD SUCCESS**; frontend lint + tsc pass, **50 file / 275 tests** | T7 `§Step 3` (807 tests); T2b `§3` ghi 806 tests trước Task 4, T4 `§Step 4` |

**Lưu ý trung thực khi đọc bảng trên:** (1) RLS đã là `t` trên cả 22 bảng **trước khi V12 chạy** (quan sát trong A0); Task 3 chỉ xác nhận trạng thái, không quy công việc bật RLS cho V12. (2) Swagger trả **401**, không phải 404 — path vẫn tồn tại sau auth. (3) "Instant navigation" chỉ được kiểm tra trên `/`, `/tours`, detail; route admin nằm ngoài phạm vi read-only và chưa mở. (4) Các suite DB-free không phải integration test và không kết nối production.

## 3. 28/11 §2.2 — Chức năng khách hàng còn thiếu/dở

| # | Vấn đề | Nhãn | Implementation / chứng cứ |
|---|---|---|---|
| 1 | Enforce xác thực email | **Closed** | `07bcbe2` thêm `app.auth.require-email-verification=true`, guard trong `AuthService`/`BookingService`; `33b8b1d` thêm `EmailVerificationFilter.java` + `EmailVerificationFilterTest.java`. Luồng login/đặt tour có xác nhận bằng unit test; **không** có authenticated E2E (xem §8). |
| 2 | Access token trong `localStorage` | **Closed** | `07bcbe2`: `fe-tour/lib/session.ts`, `lib/auth.ts`, `lib/csrf-token.ts`, `AuthCookieService.java`, `HeaderCsrfTokenRepository.java`, `CsrfProtectionTest.java`. Session hiện chỉ lưu account + CSRF token (`accessToken: ""`), key legacy `tour_access_token` bị xoá khi ghi/xoá session. Ghi chú: `AGENTS.md` vẫn mô tả access token trong localStorage — đã lỗi thời so với code hiện tại. |
| 3 | Trạng thái yêu cầu hoàn tiền cho khách | **Closed** | `33b8b1d`: `RefundMineController.java`, `fe-tour/components/trip-detail.tsx`, `lib/customer-reads.test.ts`. |
| 4 | Hóa đơn placeholder "#pending/CARD" | **Closed** | `33b8b1d`: `InvoiceController.java`, `InvoiceRepository.java`, `components/invoice-view.tsx`, `InvoiceServiceTest.java`. |
| 5 | Copy UI không phản ánh sandbox | **Closed** | `33b8b1d`: `app/(public)/tours/[id]/page.tsx`, `components/site-footer.tsx`, `components/invoice-view.tsx`, `lib/payment-copy.test.ts`. |
| 6 | `/account/bookings` thiếu lọc/tab | **Closed** | `33b8b1d`: `components/account-bookings.tsx`, `lib/booking-list.ts`, `lib/customer-booking-tabs.test.ts`. |
| 7 | Đánh giá chỉ lấy 5 đầu | **Closed** | `33b8b1d`: `components/tour-ratings.tsx`, `lib/tour-ratings.ts`, `lib/tour-ratings.test.ts`. |
| 8 | Cutoff đặt tour / trần số khách | **Closed** | `07bcbe2`: `app.booking.max-guests=${BOOKING_MAX_GUESTS:20}`, `app.booking.cutoff-hours=${BOOKING_CUTOFF_HOURS:24}` trong `application.properties`, `CreateBookingRequestValidationTest.java`. |
| 9 | Liên hệ/newsletter/wishlist/tour liên quan/i18n | **Out of scope** | `33b8b1d` bổ sung `lib/tour-related.ts` + `tour-related.test.ts`; contact/newsletter/wishlist/i18n và PDF invoice giữ ngoài phạm vi theo quyết định cũ (xem §9). |

## 4. 28/11 §3.2 — Chức năng admin còn thiếu

| # | Vấn đề | Nhãn | Implementation / chứng cứ |
|---|---|---|---|
| 1 | Revalidate cache Next.js | **Closed** | `33b8b1d`: `app/api/admin/revalidate/route.ts`, `components/admin-tours.tsx`, `tour-departures-dialog.tsx`, `admin-catalog.tsx`, `lib/revalidate-route.test.ts`. |
| 2 | Admin tạo booking hộ khách | **Closed** | `33b8b1d`: `components/admin-bookings.tsx`, `CreateBookingRequest.java` (`accountId` chỉ `ROLE_ADMIN`), `lib/admin-booking-create.test.ts`. |
| 3 | Audit log thao tác admin | **Closed** | `33b8b1d`: `AuditLog.java`, `AuditLogRepository/Service/Controller.java`, `V13__audit_log.sql`, `app/admin/audit/page.tsx`. Verified trên production: `EVT §Applied → Step 2` (`13|audit log|t`) và `EVT §Verified → Task 3 / Step 2c` (`audit_log` tồn tại). |
| 4 | State machine cho `PUT /api/bookings/{id}` | **Closed** | `07bcbe2`: `BookingStateMachine.java`, `BookingService.java`, `BookingStateMachineTest.java`. |
| 5 | Dashboard chi tiết + lọc ngày | **Closed** | `33b8b1d`: `AdminStatsService.java`, `AdminStatsResponse.java`, `components/admin-dashboard.tsx`, `AdminDashboardWindowTest.java`. Verified: app khởi động sau JPQL fix: `EVT §Successful startup (Task 2b)`. |
| 6a | Báo cáo theo từng tour | **Closed** | `33b8b1d`: `RevenueReportService.java` (revenue-by-tour), `AdminReportController.java`, `RevenueByTourTest.java`. |
| 6b | Xuất Excel | **Blocked** | Chưa có dependency được duyệt; không có tham chiếu POI/XLSX trong source. Giữ CSV UTF-8 BOM là fallback tương thích Excel. Chạy sau khi duyệt dependency: `cd j2ee/tour && ./mvnw "-Dtest=RevenueByTourTest" test` cùng focused test export mới. |
| 7a | Invoice void + tìm theo mã booking | **Closed** | `33b8b1d`: `InvoiceService.java` (đường `VOID`), `InvoiceRepository.java`, `AdminInvoiceListItem.java` (`bookingCode`). Verified: `EVT §Verified → Task 3 / Step 2b` (CHECK cho phép `VOID`). |
| 7b | Invoice PDF | **Out of scope** | Quyết định giữ bản in trình duyệt, không sinh PDF (`components/invoice-view.tsx`); nằm ngoài phạm vi theo §9. |
| 8 | Rating UI lọc/phân trang | **Closed** | `33b8b1d`: `TourRatingService.java`, `AdminRatingController.java`, `components/admin-ratings.tsx`, `AdminRatingFilterTest.java`. |
| 9 | Selector quan hệ trong form tour | **Closed** | `33b8b1d`: `components/admin-tours.tsx`, `components/admin/tour-departures-dialog.tsx`, `components/admin-catalog.tsx`. |
| 10 | Warning "instant navigation" | **Verified** | **NOT REPRODUCED / still unresolved on admin routes**, không phải đã sửa: `EVT §Task 6 → Step 3` — `grep` log dev trả exit 1, console filter `entries: []`, kể cả sau 2 client navigation; `T6 §Step 3`. Route admin chưa mở (ngoài phạm vi read-only). |
| 11 | Kiểm chứng môi trường thật | **Blocked** | Integration suite, SMTP, VNPay sandbox, authenticated E2E và accessibility audit chưa chạy — `EVT §Blocked` (lệnh và credential thiếu ở §8). Đã có read-only evidence (§2) và DB-free suites; không thay thế được các check trên. |

## 5. 28/11 §4.2 — Bảo mật còn tồn tại

| # | Vấn đề | Nhãn | Implementation / chứng cứ |
|---|---|---|---|
| 1 | Callback legacy admin-only | **Closed** | `33b8b1d`: `PspPaymentCallbackController.java` — callback public ký HMAC, route authenticated cũ giữ lại cho caller cũ. Chưa thử nghiệm live: `EVT §Blocked` (VNPay sandbox). |
| 2 | Payment thủ công ghi `SUCCESS` không cap | **Closed** | `07bcbe2`: `PaymentService.java` (cap tổng), `PaymentCapIntegrationTests.java`, `PaymentServiceTest.java`. Live sandbox vẫn Blocked. |
| 3 | `PUT /api/bookings/{id}` không state machine | **Closed** | `07bcbe2`: `BookingStateMachine.java`, `BookingUpdateRequest.java`, `BookingService.java`. |
| 4 | Email verification không bắt buộc | **Closed** | `07bcbe2` (`app.auth.require-email-verification=true`, `AuthService`) + `33b8b1d` (`EmailVerificationFilter.java`). |
| 5 | Access token trong `localStorage` | **Closed** | `07bcbe2`: cookie session + CSRF (`lib/session.ts`, `lib/auth.ts`, `AuthCookieService.java`, `HeaderCsrfTokenRepository.java`, `CsrfProtectionTest.java`). Không lưu access token phía client. |
| 6 | Rate limit chưa phủ booking/payment/VNPay; in-memory | **Closed** | `33b8b1d`: `RateLimitFilter.java` giờ có bucket `/api/bookings`, `/api/payments`, `/api/payments/vnpay/return`, `POST /api/bookings/*/payments/**`; `FixedWindowRateLimiter.java` hỗ trợ Redis, giữ fallback in-memory. Verified shared counter: `EVT §Task 5 → Step 2b/2c`. |
| 7 | `auth_tokens` không dọn định kỳ | **Closed** | `07bcbe2`: `AuthTokenCleanupService.java`, `AuthTokenRepository.java`, `AuthTokenCleanupServiceTest.java`. |
| 8 | Swagger public ở production | **Closed** | `07bcbe2` thêm `app.swagger.enabled`; `33b8b1d` thêm `springdoc.api-docs.enabled`/`springdoc.swagger-ui.enabled` + `SwaggerDisabledPropertiesTest.java`. Verified: `EVT §Task 6 → Step 2` → `401`. Caveat: 401 (path vẫn tồn tại sau auth), không phải 404. |
| 9 | Cookie `secure=false` mặc định | **Blocked** | `application.properties` vẫn `app.auth.cookie-secure=${APP_COOKIE_SECURE:false}`; giá trị env thực tế trên deployment và thuộc tính cookie qua HTTPS không được quan sát. Chạy sau: `curl -sI https://<host>/api/auth/refresh | grep -i set-cookie` với `APP_COOKIE_SECURE=true` trong env deploy. |
| 10 | Invoice không void khi hủy đơn `PAID` | **Closed** | `07bcbe2`: `InvoiceService.java` (void + audit). Verified: `EVT §Verified → Task 3 / Step 2b` (CHECK có `VOID`). |
| 11 | Rating lộ dữ liệu | **Closed** | `07bcbe2`: `TourRatingResponse.java`, `AdminTourRatingResponse.java` — response public không còn `accountId`/`accountUsername`/`bookingId`. |
| 12 | Cutoff/trần guest | **Closed** | `07bcbe2`: `app.booking.max-guests`, `app.booking.cutoff-hours`, `CreateBookingRequestValidationTest.java`. |
| 13 | Migration seed staged, chưa commit | **Closed** | Cả `V10__rating_moderation.sql` và `V11__seed_account_roles.sql` đều tồn tại trong working tree; không có rename xoá file và không có trùng version. Verified: `EVT §Applied → Step 1` "Successfully validated 15 migrations". |
| 14 | Docs lỗi thời | **Closed** | Đã sửa trong đợt này: truy vấn A0 invalid trong `docs/security/supabase-rls-verification.md` (xem §7) và pointer ở audit 28/11. Các dòng lỗi thời khác còn lại (`AGENTS.md` localStorage, `docs/admin/task-next-instant-fix-result.md` ghi 16.4.5) liệt kê ở §9. |
| 15 | Chưa kiểm chứng DB/SMTP/VNPay thật | **Blocked** | `EVT §Blocked`: integration suite cần DB riêng/uỷ quyền; SMTP cần recipient an toàn; VNPay sandbox cần credential; authenticated E2E cần datasource không phải production. Suite DB-free pass không phải bằng chứng integration. |
| 16 | JWT cũ giữ quyền sau đổi mật khẩu/khóa/hạ role | **Closed** | `33b8b1d`: `Account.tokenVersion`, `JwtService`, `JwtAuthenticationFilter`, `AccountService`, `GoogleAuthService`; working tree Task 4 bổ sung `ProfileService.java` + `ProfileServiceTest.java` cho email change (`T4 §Step 4`). Verified: cột `accounts.token_version` tồn tại — `EVT §Verified → Task 3 / Step 2d`. |

## 6. Kế hoạch khắc phục 12/01 — đối chiếu 21 task

Bốn nhóm vấn đề trong `docs/superpowers/plans/2026-12-01-feature-gap-remediation.md §Overview` (khách hàng, admin, bảo mật/production readiness, tương tác merge) được phản ánh qua bảng task dưới đây. Trạng thái ở đây là trạng thái từng finding, không phải trạng thái tick checkbox (xem §7 và `.superpowers/sdd/2026-12-02-production-verification-and-residuals/task-7-report.md` → "Step 2 — pointers and plan checkboxes").

| Task | Finding | Nhãn | Implementation / chứng cứ |
|---|---|---|---|
| 1 | Customer refund status | **Closed** | `33b8b1d`: `RefundMineController`, `trip-detail.tsx`. |
| 2 | Invoice not-found placeholder | **Closed** | `33b8b1d`: `InvoiceController/Repository/Service`, `invoice-view.tsx`. |
| 3 | Accurate payment copy | **Closed** | `33b8b1d`: `tours/[id]/page.tsx`, `site-footer.tsx`, `payment-copy.test.ts`. |
| 4 | Customer booking filters/tabs | **Closed** | `33b8b1d`: `account-bookings.tsx`, `booking-list.ts`. |
| 5 | Public ratings pagination | **Closed** | `33b8b1d`: `tour-ratings.tsx`, `lib/tour-ratings.ts`. |
| 6 | Admin edit cache revalidation | **Closed** | `33b8b1d`: `app/api/admin/revalidate/route.ts` + 3 editor. |
| 7 | Admin creates booking | **Closed** | `33b8b1d`: `CreateBookingRequest`, `admin-bookings.tsx`, `admin-booking-create.test.ts`. |
| 8 | Audit log | **Closed** | `33b8b1d`: `AuditLog*`, `V13__audit_log.sql`; Verified EVT `Applied → Step 2` + `Task 3 / Step 2c`. |
| 9 | Dashboard panels/date filter | **Closed** | `33b8b1d`: `AdminStatsService/Response`, `admin-dashboard.tsx`; Verified `EVT §Successful startup (Task 2b)`. |
| 10a | Per-tour report | **Closed** | `33b8b1d`: `RevenueReportService`, `AdminReportController`, `RevenueByTourTest`. |
| 10b | Excel export | **Blocked** | Chưa có dependency được duyệt; CSV UTF-8 BOM là fallback. Xem §4 #6b và §9. |
| 11 | Admin ratings filter/pagination | **Closed** | `33b8b1d`: `admin-ratings.tsx`, `AdminRatingFilterTest`. |
| 12 | Tour relation selectors | **Closed** | `33b8b1d`: `admin-tours.tsx`, `tour-departures-dialog.tsx`, `admin-catalog.tsx`. |
| 13 | Invoice search by booking code | **Closed** | `33b8b1d`: `InvoiceRepository`, `AdminInvoiceListItem.bookingCode`. |
| 14 | Instant-navigation warning | **Verified** | **NOT REPRODUCED / still unresolved on admin routes** trên public pages: `EVT §Task 6 → Step 3`, `T6 §Step 3`; route admin chưa kiểm tra. |
| 15 | Invalidate tokens after password change/reset | **Closed** | `33b8b1d`: `Account.tokenVersion` + `JwtService`/`JwtAuthenticationFilter`/`AccountService`/`GoogleAuthService`; working tree Task 4 cho email change. Verified V14: `EVT §Verified → Task 3 / Step 2d`. |
| 16 | Global email-verification enforcement | **Closed** | `07bcbe2` + `33b8b1d` (`EmailVerificationFilter`, `EmailVerificationFilterTest`). |
| 17 | Shared rate limits | **Verified** | Implementation `33b8b1d` (`FixedWindowRateLimiter` Redis + fallback, `RateLimitFilter` buckets). Chứng cứ live: `EVT §Task 5 → Step 2b/2c`. Trong plan chỉ Step 1 được tick bởi Task 5; Step 4 cố tình giữ unchecked. |
| 18 | Fully disable Swagger | **Verified** | Config `33b8b1d` (`springdoc.*`); `SwaggerDisabledPropertiesTest` pass trong suite DB-free; live `401` theo `EVT §Task 6 → Step 2`. |
| 19 | Public signed PSP callback | **Closed** | `33b8b1d`: `PspPaymentCallbackController`. Không thử sandbox live (`EVT §Blocked`). |
| 20 | Apply and verify V12 | **Verified** | `EVT §Applied → A0, Step 1, Step 2` và `EVT §Verified → Task 3`: V12–V14 `success=t`, 22 bảng RLS, không grant, CHECK có VOID, `audit_log`, `token_version`. |
| 21 | Runtime verification evidence | **Blocked** | Integration/SMTP/VNPay/authenticated E2E/a11y chạy sau — `EVT §Blocked`; command ở §8. Phần read-only đã Verified ở §2. |

## 7. Residual phát hiện trong đợt kiểm chứng 2026-12-02

| ID | Residual | Nhãn | Fix / chứng cứ |
|---|---|---|---|
| R1 | JPQL constructor expression dùng tên nguồn `AdminStatsResponse.DashboardItem` (nested record) → app không start | **Closed** | Working tree: `tour/src/main/java/com/j2ee/tour/repository/BookingRepository.java` và `PaymentRepository.java` dùng `AdminStatsResponse$DashboardItem(`; test `NestedConstructorQuerySyntaxTest.java` (2/2 fail trước, 2/2 pass sau); `T2b §1-4`. Verified: `Started TourApplication` — `EVT §Successful startup (Task 2b)`. **Chưa commit.** |
| R2 | Đổi email profile không tăng `tokenVersion` → access JWT cũ còn hiệu lực | **Closed** | Working tree: `ProfileService.java` (increment null-safe trong branch `emailChanged`) + `ProfileServiceTest#emailChangeIncrementsTokenVersion`; `T4 §Step 2-4` (focused test fail trước/pass sau; suite 807 tests). **Chưa commit.** |
| R3 | A0 checklist dùng `has_table_privilege(c.oid,'ALTER')` — không phải privilege type hợp lệ | **Closed** | `docs/security/supabase-rls-verification.md` mục `A0` đổi sang dạng owner/superuser/membership đã chứng minh ở `EVT §Applied → A0`; kèm ghi chú **sửa tài liệu, không đổi production**. **Chưa commit.** |

## 8. Các check bị Blocked — thiếu gì và chạy lệnh nào sau

Tất cả nêu đúng theo `EVT §Blocked`; không check nào được đánh giá là pass.

| Check | Thiếu chính xác | Lệnh chạy sau |
|---|---|---|
| Supabase Data API / PostgREST REST | Supabase project URL và key `anon`/`service_role` từ dashboard (không có trong `tour/.env`) + uỷ quyền REST read | `curl -s -o /dev/null -w '%{http_code}\n' -H "apikey: $SUPABASE_ANON_KEY" -H "Authorization: Bearer $SUPABASE_ANON_KEY" "$SUPABASE_URL/rest/v1/accounts?select=accountId&limit=1"` — kỳ vọng không phải 200/empty cho anon (không lộ dữ liệu) |
| SMTP | Recipient an toàn + uỷ quyền gửi thật (`SPRING_MAIL_*` có trong `.env` nhưng không gửi) | chạy backend với mail enabled trên datasource không phải production, trigger 1 email được uỷ quyền rồi đọc log SMTP cho đúng 1 delivery |
| VNPay sandbox callback | Test credential/sandbox + uỷ quyền (sẽ tạo payment data) | tạo signed sandbox URL, gửi return/IPN tới backend local, kiểm tra dedup theo `payment_provider_txn_id` trong `PaymentService` |
| Authenticated E2E (login → booking → payment → admin writes) | Không được phép write trên production; cần datasource/test account không phải production | `cd j2ee/tour && ./mvnw "-Dtest=*IntegrationTests" test` với test datasource, hoặc chạy frontend `http://localhost:3000` với backend local |
| Excel export (§4 #6b) | Dependency chưa được duyệt | review dependency rồi chạy focused export test |
| Cookie secure live | Giá trị `APP_COOKIE_SECURE` thực tế trên deployment chưa quan sát được | `curl -sI https://<host>/api/auth/refresh \| grep -i set-cookie` với `APP_COOKIE_SECURE=true` |

## 9. Product gap / out-of-scope còn lại

- **Excel export** chưa có (§4 #6b, §6 task 10b); CSV UTF-8 BOM vẫn là fallback tương thích Excel.
- **PDF invoice** không nằm trong phạm vi — giữ bản in trình duyệt.
- Contact / newsletter / wishlist / i18n giữ ngoài phạm vi theo `docs/feature-list.md`; tour-related đã được bổ sung bởi `33b8b1d`.
- **Instant navigation** chưa được xác minh trên route admin; public pages không tái hiện (`EVT §Task 6 → Step 3`).
- Next.js cài đặt là **16.4.3** dù `package.json` khai `^16.4.5`; lần đầu `npm run dev` bị chặn bởi thông báo nâng cấp và cần chạy lại; nâng cấp không được thực hiện (`EVT §Task 6 → Setup and deviations`).
- Cảnh báo next/image `sizes="100vw"` và `scroll-behavior: smooth` là cosmetic, không có lỗi chức năng (`EVT §Task 6 → Step 1`).
- RLS đã bật trước V12 (§2 lưu ý 1); Swagger trả 401 thay vì 404 (§2 lưu ý 2).
- Docs lỗi thời còn sót: `AGENTS.md` (access token localStorage), `docs/admin/task-next-instant-fix-result.md` (16.4.5) — chỉ sửa A0 và pointer trong đợt này.

## 10. Integrity / commit

- **Không commit, không push.** Mọi thay đổi của đợt 2026-12-02 nằm trong working tree; trừ `07bcbe2` và `33b8b1d` (có trước đợt này) không có commit nào khác được tạo bởi verification work.
- Chỉ V12, V13, V14 được áp dụng, và chỉ bởi Flyway trong lúc Spring Boot startup (`EVT §Applied`); không sửa migration V1–V11, không DDL/DML thủ công, không SECURITY DEFINER/GRANT workaround.
- Mọi SQL trực tiếp trong EVT là `SELECT`; credential chỉ referenced bằng tên biến môi trường; host JDBC trong log được redact. Không có secret trong file này.
