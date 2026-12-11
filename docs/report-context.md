# Báo cáo ngữ cảnh dự án — Website đặt tour du lịch J2EE

> **Ngày rà soát:** 2026-12-11. **Phạm vi:** chỉ đọc mã nguồn, migration, cấu hình, tài liệu trong repo `j2ee/`.
> **Không thực hiện:** Git, build, chạy test, kết nối DB/dịch vụ thật, đọc `.env`/bí mật.
> **Nguyên tắc:** chỉ ghi nhận điều có bằng chứng trong file hiện tại; phân biệt rõ *đã triển khai*, *đã có bằng chứng chạy test*, *mới lên kế hoạch*, và *đã bị gỡ*.

## 1. Tổng quan

Repo là **monorepo** gồm hai ứng dụng:

| Thư mục | Vai trò | Công nghệ chính |
|---|---|---|
| `tour/` | REST API, nghiệp vụ, truy cập DB, xác thực, thanh toán, email, hàng đợi, chat hỗ trợ AI | Spring Boot 4.1.1, Java 21, PostgreSQL, Flyway |
| `fe-tour/` | Giao diện khách hàng và bảng điều khiển nội bộ | Next.js App Router, React 19, TypeScript, Tailwind 4 |

Bài toán: quản lý tour, lịch khởi hành, đặt chỗ theo sức chứa, thanh toán, hóa đơn, đánh giá, khuyến mãi, thông báo và vận hành. Hệ thống có 4 vai trò: khách chưa đăng nhập (Guest), `ROLE_USER`, `ROLE_STAFF`, `ROLE_ADMIN`.

**Kết luận nhanh về độ tin cậy tài liệu:** nhiều tài liệu cũ đã lệch so với mã hiện tại — đặc biệt về **hoàn tiền (đã bị gỡ)**, **phạm vi migration**, **vai trò STAFF** và **chat hỗ trợ/RAG (đã triển khai ở V26)**. Báo cáo này ưu tiên mã nguồn.

## 2. Kiến trúc hệ thống

```mermaid
flowchart LR
  subgraph Browser["Trình duyệt"]
    FE["Next.js 16 App Router\n(React 19, RSC, Tailwind 4)"]
    RT["Supabase Realtime client\nBroadcast channel tour:<id>"]
  end

  subgraph Backend["Spring Boot 4.1.1 / Java 21"]
    SEC["Security filter chain\nJWT + refresh cookie + CSRF"]
    API["REST Controllers"]
    SVC["Services / Transaction"]
    OUT["Outbox + Relay\n(in-app, business email, security email)"]
  end

  DB[("PostgreSQL (Supabase)\nFlyway V1–V29")]
  REDIS[("Redis cache\n(tùy chọn, TTL 10m)")]
  MQ["RabbitMQ / CloudAMQP\n(opt-in, mặc định tắt)"]
  SMTP["SMTP"]
  CLOUD["Cloudinary REST"]
  VNPAY["VNPay Sandbox"]
  GOOGLE["Google Identity Services"]

  FE -->|HTTPS JSON + cookie| SEC --> API --> SVC --> DB
  SVC --> REDIS
  OUT --> MQ --> SMTP
  SVC --> SMTP
  SVC --> CLOUD
  SVC --> VNPAY
  SEC --> GOOGLE
  FE -.->|WebSocket/HTTP broadcast| RT -.->|Realtime service| RT
```

Điểm kiến trúc đáng chú ý:

- Backend là **nguồn sự thật duy nhất** và là nơi duy nhất ghi dữ liệu; frontend gọi trực tiếp API, không có lớp BFF.
- Supabase Realtime **không đọc bảng**: frontend dùng kênh Broadcast công khai; backend không phát sự kiện. Vì vậy số ghế hiển thị là *eventually consistent*, chỉ mang tính hiển thị ([`docs/realtime-seat-availability.md`](realtime-seat-availability.md)).
- Email giao dịch đi qua **outbox trong DB**; chỉ chuyển tiếp qua RabbitMQ khi bật `RABBITMQ_ENABLED=true` ([`application.properties:114-118`](../tour/src/main/resources/application.properties), [`tour/README.md`](../tour/README.md)).
- Chat hỗ trợ khách là widget `SupportChat` ở frontend, nhưng việc trả lời do backend thực hiện bằng Spring AI + pgvector RAG trên `support_policy_vectors` (V26); `POST /api/support/chat` chỉ mở cho `ROLE_USER`.
- RLS đã bật cho các bảng ứng dụng từ V12 và được mở rộng ở V28 cho các bảng tạo sau V12 (audit/outbox/thông báo/vector): `ENABLE`, không thêm policy mở — lớp phòng thủ cho Supabase Data API; backend kết nối bằng quyền schema-owner nên không bị chặn.
- `/v3/api-docs` và Swagger UI **không công khai theo mặc định**: `app.swagger.enabled` (`SWAGGER_ENABLED`) mặc định `false`; chưa xác thực thì nhận `401` và tài liệu không được phục vụ.

## 3. Công nghệ và phiên bản (theo file phụ thuộc)

**Backend** — [`tour/pom.xml`](../tour/pom.xml):

- Spring Boot **4.1.1**, Java **21**, Maven wrapper.
- Spring WebMVC, Security, Data JPA, Validation, Cache, Data Redis, Mail, AMQP, Actuator.
- PostgreSQL driver, Flyway (`flyway-core`, `flyway-database-postgresql`, `spring-boot-flyway`).
- JJWT **0.13.0** (HS256), springdoc **3.1.1**, Lombok, libphonenumber.
- Spring AI **2.0.2**: Gemini chat/embedding, pgvector vector store, Tika document reader (cho chat hỗ trợ/RAG) ([`tour/pom.xml`](../tour/pom.xml)).
- Không dùng MapStruct (mapper viết tay); Cloudinary gọi bằng `java.net.http.HttpClient`, không có SDK.

**Frontend** — [`fe-tour/package.json`](../fe-tour/package.json):

- `next` **^16.4.5**, `react`/`react-dom` **19.3.0**, TypeScript **^5**, Tailwind **^4**.
- `@supabase/supabase-js` **2.120.0** (Realtime), `libphonenumber-js`.
- Vitest **^4.1.12**, ESLint **^9**, `eslint-config-next` 16.4.6.
- Không có thư viện state/data/form (Redux, TanStack Query, React Hook Form…); ưu tiên Server Component và store nội bộ.

**Hạ tầng / tích hợp:** PostgreSQL (Supabase), Redis (cache đọc), RabbitMQ (email), SMTP, Cloudinary, VNPay Sandbox PAY 2.1.0, Google Identity Services.

## 4. Thiết kế cơ sở dữ liệu

### 4.1 Lịch sử migration

Thư mục [`tour/src/main/resources/db/migration/`](../tour/src/main/resources/db/migration):

- Có **V1–V16, V18, V20–V29**; **thiếu V17 và V19** (chưa bao giờ được dùng); mới nhất là **V29**.
- Flyway baseline **0**, `baseline-on-migrate=true`; Hibernate `ddl-auto=validate` ([`application.properties:32-36`](../tour/src/main/resources/application.properties)).
- V16 **xóa bảng `refunds`** ([`V16__drop_refunds.sql`](../tour/src/main/resources/db/migration/V16__drop_refunds.sql)).
- V12 chứa lệnh bật RLS cho các bảng ứng dụng, thu hồi quyền Data API và mở rộng CHECK hóa đơn thêm `VOID` ([`V12__security_hardening.sql`](../tour/src/main/resources/db/migration/V12__security_hardening.sql)); tài liệu xác minh ghi RLS đã bật từ trước V12.
- V13 thêm `audit_log`; V14 thêm `accounts.token_version`; V18/V20–V22 là outbox email; V23/V24 là thông báo trong ứng dụng; V25 là nhắc lịch.
- V26 thêm `support_policy_vectors` (pgvector) cho chat hỗ trợ/RAG ([`V26__support_rag.sql`](../tour/src/main/resources/db/migration/V26__support_rag.sql)).
- V27 (trên `origin/main`) thêm đổi email an toàn: `pending_email` + token `EMAIL_CHANGE`.
- V28 bật RLS cho 9 bảng tạo sau V12: `audit_log`, `business_email_outbox`, `business_email_delivery`, `security_email_outbox`, `security_email_secrets`, `security_email_delivery`, `inapp_notification_outbox`, `inapp_notifications`, `support_policy_vectors` — `ENABLE`, không policy mở.
- V29 thêm tìm kiếm tour không dấu tiếng Việt (`unaccent`, [`V29__search_accent.sql`](../tour/src/main/resources/db/migration/V29__search_accent.sql)).

### 4.2 ERD (thực thể chính)

```mermaid
erDiagram
  ACCOUNT_ROLES ||--o{ ACCOUNTS : "role_id"
  ACCOUNTS ||--o| CUSTOMERS : "account_id"
  ACCOUNTS ||--o{ BOOKINGS : "account_id"
  ACCOUNTS ||--o{ AUTH_TOKENS : "account_id"
  ACCOUNTS ||--o{ REFRESH_TOKENS : "account_id"
  ACCOUNTS ||--o{ TOUR_RATINGS : "account_id"
  ACCOMMODATIONS ||--o{ TOURS : "accommodation_id"
  TOUR_GUIDES ||--o{ TOURS : "tour_guide_id"
  PROMOTIONS ||--o{ TOURS : "promotion_id"
  TOURS ||--o{ TOUR_IMAGES : "tour_id"
  TOURS ||--o{ TOUR_DEPARTURES : "tour_id"
  TOURS ||--o{ TOUR_RATINGS : "tour_id"
  TOURS }o--o{ TOURIST_DESTINATIONS : "tour_destinations"
  TOURS }o--o{ TRAVEL_VEHICLES : "tour_vehicles"
  TOUR_DEPARTURES ||--o{ BOOKINGS : "departure_id"
  BOOKINGS ||--o{ TRAVELERS : "booking_id"
  BOOKINGS ||--o{ PAYMENTS : "booking_id"
  BOOKINGS ||--o| INVOICES : "booking_id"
  BOOKINGS ||--o| TOUR_RATINGS : "booking_id"
  BOOKINGS }o--o| PROMOTIONS : "promotion_id"
  INVOICES }o--o{ PROMOTIONS : "invoice_promotions"

  ACCOUNTS {
    bigint account_id PK
    varchar username UK
    varchar password
    varchar account_email
    varchar google_sub UK
    boolean password_set
    smallint email_verified
    smallint status
    int token_version
    bigint role_id FK
  }
  TOUR_DEPARTURES {
    bigint departure_id PK
    bigint tour_id FK
    timestamp departure_start_date
    timestamp departure_end_date
    int departure_capacity
    int departure_booked_slots
    decimal departure_price
    varchar departure_status
  }
  BOOKINGS {
    bigint booking_id PK
    varchar booking_code UK
    bigint account_id FK
    bigint departure_id FK
    int booking_guest_count
    decimal booking_total_amount
    varchar booking_status
    bigint promotion_id FK
  }
  PAYMENTS {
    bigint payment_id PK
    bigint booking_id FK
    decimal payment_amount
    varchar payment_method
    varchar payment_provider_txn_id UK
    varchar payment_status
    timestamp payment_paid_at
  }
```

Ghi chú schema:

- `tours` **không còn** giá/ngày/sức chứa; các trường này chuyển sang `tour_departures` ở V4 ([`V4__normalize_tour_schema.sql`](../tour/src/main/resources/db/migration/V4__normalize_tour_schema.sql)).
- `bookings` có `promotion_id` và `travelers` có `traveler_phone`/`traveler_email` từ V5.
- `payments` giữ cả giao dịch thất bại để kiểm toán; unique index trên `payment_provider_txn_id` khi khác NULL.
- `tour_ratings` 1-1 với `bookings` (mỗi booking chỉ đánh giá một lần), có `rating_status` từ V10.
- Bảng outbox (`business_email_outbox`, `security_email_outbox`, `inapp_notification_outbox`) và `inapp_notifications` là hạ tầng giao nhận, không phải miền nghiệp vụ chính.
- Bảng `support_policy_vectors` (V26) là kho vector RAG cho chat hỗ trợ, nằm ngoài ERD nghiệp vụ ở trên.
- Bảng `accounts` có từ schema nền trước Flyway; V3 thêm unique email, V9 thêm `google_sub`/`password_set`, V14 thêm `token_version`.

## 5. Chức năng đã triển khai

- **Xác thực:** đăng ký/đăng nhập email + BCrypt, Google ID token; access JWT HS256 15 phút trong cookie HttpOnly path `/api` (hoặc Bearer), refresh token opaque xoay vòng 7 ngày trong cookie HttpOnly path `/api/auth`; phát hiện reuse và thu hồi phiên. CSRF token do backend cấp, frontend lưu localStorage và gửi header `X-XSRF-TOKEN`. Có quên/đặt lại mật khẩu, xác thực email, đổi mật khẩu, `GET /api/auth/me`. Rate limit 60 giây, ưu tiên Redis, fallback JVM ([`RateLimitFilter`](../tour/src/main/java/com/j2ee/tour/security/RateLimitFilter.java)).
- **Tour và đặt chỗ:** catalogue công khai `GET /api/tours`, `/api/tours/{id}`, `/api/tours/destinations`, `/api/tours/{id}/departures`; quản trị tour/lịch/điểm đến/lưu trú/xe/hướng dẫn viên/ảnh/khuyến mãi. Đặt chỗ chỉ cho `ROLE_USER` (admin đặt hộ), yêu cầu email xác thực, tối đa 20 khách, cắt trước 24 giờ. Khóa bi quan `findByIdForUpdate` trên `tour_departures`; ghế ở `departure_booked_slots`.
- **Vòng đời booking:** `PENDING → PAID → CONFIRMED → COMPLETED`; hủy chỉ cho `PENDING` chưa thanh toán; `PAID` khi tổng payment `SUCCESS ≥` tổng tiền booking. Chống trùng lịch hướng dẫn viên bằng `GuideOverlapValidator` + trigger V8.
- **Thanh toán:** `CASH | VNPAY | MOMO | CARD`, trạng thái `PENDING | SUCCESS | FAILED`; mock payment mặc định tắt (`PAYMENT_MOCK_ENABLED=false`); VNPay Sandbox ký HMAC-SHA512, cửa sổ 15 phút, cấu hình trống thì fail closed. Hóa đơn `PAID | UNPAID | VOID`, tạo khi thanh toán đủ, bị VOID khi hủy lịch.
- **Hoàn tiền đã bị gỡ hoàn toàn:** V16 xóa bảng `refunds`; không còn `RefundService`/`RefundController`; `BookingService.cancel` trả 409 “Refund support was removed; paid and confirmed bookings cannot be cancelled”; state machine không cho `PAID|CONFIRMED → CANCELLED` ([`BookingService.java:50-51,388-410`](../tour/src/main/java/com/j2ee/tour/service/BookingService.java)). Hủy lịch khởi hành vẫn hủy booking PENDING/PAID/CONFIRMED, VOID hóa đơn, giải phóng ghế, gửi email nhưng **không hoàn tiền** ([`TourDepartureService.java:103-121`](../tour/src/main/java/com/j2ee/tour/service/TourDepartureService.java)).
- **Thông báo và tác vụ nền:** thông báo trong ứng dụng (danh sách, chưa đọc, đọc/đọc tất cả); outbox email nghiệp vụ + bảo mật (AES-256-GCM), retry, DLQ, publisher confirm; nhắc thanh toán/khởi hành mặc định tắt, idempotent; job đóng lịch mặc định bật; job hết hạn giữ chỗ mặc định tắt, hold 30 phút.
- **Chat hỗ trợ AI:** widget `SupportChat` trong layout công khai; `POST /api/support/chat` chỉ cho `ROLE_USER`; Spring AI (Gemini) + RAG trên `support_policy_vectors` (chính sách nạp từ `classpath:rag/store-policy.docx` khi ingestion bật; cấu hình `app.support.*`, mặc định bật) kèm công cụ tra cứu tour/booking/hồ sơ/thanh toán của chính người dùng.
- **Khác:** đánh giá 1–5 sao sau hoàn thành có kiểm duyệt; khuyến mãi theo mã/giới hạn lượt/đơn tối thiểu; báo cáo doanh thu CSV; audit log thay đổi quản trị; upload ảnh Cloudinary cho quản trị (`POST /api/admin/uploads`).

## 6. Luồng nghiệp vụ chính

### 6.1 Đặt tour và thanh toán

```mermaid
sequenceDiagram
  participant U as Khách (Next.js)
  participant A as API Spring Boot
  participant D as PostgreSQL
  participant P as Cổng thanh toán

  U->>A: POST /api/bookings (departure, guests, travelers)
  A->>D: SELECT departure FOR UPDATE
  A->>A: kiểm tra cutoff, sức chứa, email, promotion
  A->>D: INSERT booking PENDING + travelers; +booked_slots
  A-->>U: 201 booking
  U->>A: POST /api/bookings/{id}/payments/vnpay
  A->>P: tạo URL thanh toán (ký HMAC)
  P-->>U: redirect thanh toán
  P->>A: IPN / return
  A->>D: ghi payment SUCCESS (idempotent theo txn id)
  A->>D: nếu tổng SUCCESS >= total → booking PAID + invoice
  A-->>U: trạng thái PAID
  U->>A: POST /api/bookings/{id}/confirm
  A->>D: PAID → CONFIRMED
```

### 6.2 Đăng nhập và phiên

```mermaid
sequenceDiagram
  participant B as Trình duyệt
  participant A as API
  participant D as DB

  B->>A: POST /api/auth/login
  A->>D: kiểm tra BCrypt, trạng thái, email
  A-->>B: access JWT 15m + refresh cookie HttpOnly 7d + CSRF token
  B->>A: GET /api/auth/me (Bearer)
  A-->>B: tài khoản
  B->>A: POST /api/auth/refresh (cookie + X-XSRF-TOKEN)
  A->>D: xoay refresh token (phát hiện reuse)
  A-->>B: access mới + cookie mới + CSRF mới
```

### 6.3 Hủy lịch khởi hành (không hoàn tiền)

```mermaid
sequenceDiagram
  participant S as STAFF/ADMIN
  participant A as API
  participant D as DB

  S->>A: PUT /api/tour-departures/{id} status=CANCELLED
  A->>D: khóa departure
  loop mỗi booking PENDING/PAID/CONFIRMED
    A->>D: booking → CANCELLED
    A->>D: invoice → VOID (nếu có)
    A->>D: enqueue email BOOKING_CANCELLED
  end
  A->>D: booked_slots = 0
  Note over A,D: Không tạo refund/không hoàn tiền
```

## 7. Phân quyền

Nguồn chuẩn: [`SecurityConfig.java:105-181`](../tour/src/main/java/com/j2ee/tour/security/SecurityConfig.java). STAFF là **allow-list method/path**, không phải toàn bộ `/api/admin/**`.

| Nhóm chức năng | Guest | USER | STAFF | ADMIN |
|---|---|---|---|---|
| Xem tour công khai, health | ✅ | ✅ | ✅ | ✅ |
| Đăng ký/đăng nhập/quên mật khẩu/Google/refresh/logout | ✅ (POST auth) | ✅ | ✅ | ✅ |
| Hồ sơ cá nhân (`/api/profile`) | ❌ | ✅ | ✅ | ✅ |
| Tạo booking | ❌ | ✅ | ❌ | ✅ (đặt hộ) |
| Sửa/xóa booking | ❌ | ✅ (của mình) | ❌ | ✅ |
| Xác nhận/hoàn thành/hủy booking | ❌ | ✅ (của mình) | ✅ (confirm/complete; hủy PENDING) | ✅ |
| Thanh toán mock/VNPay cho booking | ❌ | ✅ (của mình) | ❌ | ✅ |
| Xem hóa đơn của mình | ❌ | ✅ | ✅ | ✅ |
| Đọc danh sách booking/payment/customer/departure/passenger | ❌ | ❌ | ✅ | ✅ |
| Ghi payment thủ công (CASH), xem payment | ❌ | ❌ | ✅ | ✅ |
| Reconcile VNPay quản trị (`POST /api/admin/payments/{id}/reconcile`) | ❌ | ❌ | ❌ | ✅ |
| Quản lý tour, lịch, giá, khuyến mãi, tài khoản, ảnh | ❌ | ❌ | ❌ | ✅ |
| Xóa đánh giá, audit log, báo cáo doanh thu, dashboard | ❌ | ❌ | ❌ | ✅ |
| Upload ảnh Cloudinary | ❌ | ❌ | ❌ | ✅ |
| Thông báo trong ứng dụng | ❌ | ✅ (của mình) | ✅ | ✅ |
| Chat hỗ trợ (`POST /api/support/chat`) | ❌ | ✅ | ❌ | ❌ |

Quy tắc bổ sung trong service:

- Booking chỉ dành cho tài khoản khách (`ROLE_USER`) hoặc admin; STAFF bị từ chối khi tạo booking.
- Chỉ admin được đổi chủ booking/trạng thái hoặc đặt hộ tài khoản khác.
- Hủy booking: PAID/CONFIRMED luôn 409; STAFF chỉ hủy PENDING chưa thanh toán.
- Frontend admin gate: ADMIN thấy toàn bộ; STAFF chỉ vào `bookings`, `notifications`, `payments`, `customers`, `invoices`, `departures` (và trang chi tiết/passengers) ([`lib/admin-permissions.ts`](../fe-tour/lib/admin-permissions.ts), [`lib/admin-navigation.ts`](../fe-tour/lib/admin-navigation.ts)).

## 8. Giao diện và tuyến đường

Các trang thực tế trong [`fe-tour/app/`](../fe-tour/app):

| Nhóm | Tuyến |
|---|---|
| Công khai | `/` (trang chủ), `/tours`, `/tours/[id]`, `/login`, `/register`, `/forgot-password`, `/reset-password`, `/verify-email` |
| Thanh toán | `/payment`, `/payment/vnpay-return`, `/invoices/[bookingId]` |
| Tài khoản | `/account/bookings`, `/account/bookings/[id]`, `/account/notifications`, `/account/profile`, `/my-trips`, `/my-trips/[id]` |
| Quản trị | `/admin`, `/admin/accounts`, `/admin/audit`, `/admin/bookings`, `/admin/catalog`, `/admin/customers`, `/admin/customers/[id]`, `/admin/departures`, `/admin/departures/[id]/passengers`, `/admin/invoices`, `/admin/invoices/[bookingId]`, `/admin/notifications`, `/admin/payments`, `/admin/promotions`, `/admin/ratings`, `/admin/tours` |

Đặc điểm frontend:

- Access token **không còn lưu localStorage** (dùng access cookie HttpOnly); chỉ lưu tài khoản (`tour_account`) và CSRF (`tour_csrf_token`); refresh cookie do trình duyệt giữ ([`lib/session.ts`](../fe-tour/lib/session.ts), [`lib/auth.ts`](../fe-tour/lib/auth.ts)).
- `apiRequest` dùng `credentials: "include"`, header `X-XSRF-TOKEN`, timeout và `AbortSignal` ([`lib/api.ts`](../fe-tour/lib/api.ts)).
- Cache Server Component cho catalogue tĩnh (`"use cache"`, tag `tours`); bộ lọc động bỏ cache ([`lib/tours.ts`](../fe-tour/lib/tours.ts)).
- Realtime ghế: kênh `tour:<tourId>`, sự kiện `seat-change`; sau sự kiện client gọi lại API để đối soát ([`components/live-departure-seats.tsx`](../fe-tour/components/live-departure-seats.tsx), [`lib/realtime.ts`](../fe-tour/lib/realtime.ts)).
- Chat hỗ trợ là widget trong `public-layout` (không có route riêng); API chỉ nhận `ROLE_USER`, nên khách chưa đăng nhập gọi API sẽ nhận `401`.

## 9. Kiểm thử và bằng chứng xác minh

### 9.1 Thống kê tĩnh (đếm file hiện tại)

| Loại | Số lượng |
|---|---|
| File Java trong `tour/src/test` | **123** |
| Trong đó `*Test.java` | **107** |
| Trong đó `*IntegrationTests.java` | **12** |
| File test frontend (`*.test.ts` + `*.test.tsx`, không gồm `node_modules`) | **65** (56 + 9) |

Số đếm tại **HEAD `0f429415`** (2026-12-11), không phải số test đã chạy; sẽ lệch ngay khi release này thêm test. Đếm lại bằng `(Get-ChildItem -Recurse tour/src/test -Filter *.java).Count` (backend) và glob `*.test.ts*` trong `fe-tour` loại `node_modules` (frontend).

### 9.2 Kết quả đã được ghi lại trong tài liệu

| Thời điểm / nguồn | Nội dung | Giới hạn |
|---|---|---|
| 2026-12-02, `docs/feature-audit-2026-12-02.md` | Backend không cần DB: **807 test**, 0 lỗi; frontend lint + tsc + **50 file/275 test** | Không chạy integration, E2E, a11y |
| 2026-12-02, `docs/security/production-verification-2026-12-02.md` | Flyway áp V12–V14 lên Supabase thật; RLS 23 bảng; app khởi động thành công; trang công khai HTTP 200 | Chỉ đọc/khởi động, không ghi nghiệp vụ |
| MQ1–MQ6 (`docs/admin/task-mq*-result.md`) | Các nhóm test tập trung 14/136/112/176/159 test; MQ5 frontend **61 file/344 test** | Mock DB/SMTP/broker; chưa xác minh dịch vụ thật |
| 2026-11-28, `docs/feature-audit-2026-11-28.md` | 619 test backend (Java 26), 241 test frontend | Không phải môi trường Java 21 |

**Chưa có bằng chứng chạy:** integration suite đầy đủ, E2E có đăng nhập, SMTP thật, giao dịch VNPay sandbox, kiểm thử accessibility, và **build production frontend gần nhất**.

### 9.3 CI

[`.github/workflows/ci.yml`](../.github/workflows/ci.yml) chạy:

- Backend: `bash ./mvnw -B "-Dtest=!*IntegrationTests,!TourApplicationTests" test` (loại test cần PostgreSQL thật).
- Frontend: cài đặt, lint, test, build.
- Chỉ kiểm tra, **không deploy, không dùng secret**. Chưa thấy bằng chứng CI đã chạy thành công trong tài liệu.

## 10. Triển khai và vận hành

- **DB:** Supabase PostgreSQL; Flyway chạy khi khởi động; `ddl-auto=validate` buộc schema khớp entity.
- **Biến môi trường chính:** `SPRING_DATASOURCE_*`, `JWT_SECRET`, `APP_CORS_ALLOWED_ORIGINS`, `APP_COOKIE_SECURE`, `SPRING_CACHE_TYPE`, `RABBITMQ_ENABLED`, `SPRING_MAIL_*`, `VNPAY_*`, `CLOUDINARY_*`, `GOOGLE_CLIENT_ID`.
- **Redis:** bật mặc định, TTL 10 phút; có thể tắt bằng `SPRING_CACHE_TYPE=none`. Tài liệu ghi Redis Cloud cấu hình demo, chưa siết TLS/CIDR.
- **RabbitMQ:** mặc định tắt; bật mới đẩy email qua hàng đợi. Không có cơ chế gửi song song/fallback nếu tắt.
- **Frontend:** `npm run dev|build|start`; gọi API qua `NEXT_PUBLIC_API_URL`; Realtime cần `NEXT_PUBLIC_SUPABASE_URL` + publishable key, thiếu thì tắt êm.
- **Đóng gói:** chỉ có `tour/Dockerfile.redis`; gốc repo có `Procfile` (Heroku) chạy jar backend; **không thấy** Dockerfile backend/frontend, `docker-compose` hay `vercel.json`, và repo không chứa URL triển khai thật.
- **Trạng thái triển khai:** DB Supabase đã được xác minh read-only; frontend/backend chưa có bằng chứng deploy công khai.

## 11. Hạn chế và nợ kỹ thuật

1. **Hoàn tiền đã bị gỡ (V16).** README gốc, `tour/AGENTS.md`, `docs/feature-list.md` và `docs/api-spec.md` đã được đồng bộ trong đợt sửa tài liệu F13. Các báo cáo lịch sử (`docs/archive/`, `feature-audit-*`) vẫn nhắc refund đúng với thời điểm chúng được viết và không nên dùng làm đặc tả hiện tại. Code hiện tại không có refund; hủy PAID/CONFIRMED trả 409.
2. **Hủy lịch khởi hành không đền bù.** Booking đã thanh toán bị hủy, hóa đơn VOID, không hoàn tiền — rủi ro nghiệp vụ và pháp lý cần quyết định lại.
3. **Đối soát VNPay muộn.** Thanh toán thành công đến sau khi booking hết hạn cần admin reconcile; chưa có cơ chế tự động bền vững (được nêu trong `docs/admin/task-post-merge-audit-result.md`).
4. **Hủy một phần.** Booking PENDING đã có giao dịch SUCCESS không thể hủy; có thể kẹt trạng thái nếu giao dịch treo.
5. **Không có integration/E2E/a11y trong vòng xác minh mới nhất.** CI chỉ chạy test không DB.
6. **Phụ thuộc tùy chọn.** Redis/RabbitMQ/SMTP/VNPay/Cloudinary đều có thể tắt; hệ thống vẫn chạy nhưng mất cache/email/thanh toán/upload tương ứng.
7. **Realtime không tin cậy tuyệt đối.** Kênh công khai có thể bị gửi số ghế giả; chỉ là hiển thị, API vẫn chặn bán quá.
8. **Lệch phiên bản frontend.** Tài liệu ghi Next.js cài 16.4.3 trong khi `package.json` khai báo `^16.4.5`; chưa nâng cấp.
9. **Migration V17/V19 không tồn tại** (chưa bao giờ được dùng); dải migration hiện tại là V1–V29. Lịch sử Flyway trên DB thật mới dừng ở V14 tại thời điểm xác minh 2026-12-02 — cần xác minh lại trước khi áp dụng lên DB dùng chung.
10. **Chat hỗ trợ/RAG đã triển khai (V26).** Spring AI 2.0.2 (Gemini + pgvector + Tika), bảng `support_policy_vectors`, ingestion chính sách, `SupportChatService` và widget frontend đều có trong repo — không còn là thiết kế dự thảo. Rủi ro còn lại: chất lượng trả lời phụ thuộc cấu hình Gemini/embedding và dữ liệu ingestion; API chỉ mở cho `ROLE_USER`; tắt `app.support.enabled` thì mất tính năng. Đã có test đơn vị (`SupportChatServiceTest`, `SupportChatControllerTest`), chưa có bằng chứng chạy với dịch vụ AI thật trong lần rà soát này.
11. **Phân quyền admin ở frontend chỉ là UX gate**, không có middleware/proxy; API mới là nơi thực thi quyền. Mọi trang admin đều `instant = false` và tải dữ liệu sau khi mount.

## 12. Đối chiếu tài liệu cũ với mã hiện tại

| Tài liệu nói | Mã hiện tại |
|---|---|
| README gốc: migration `V1–V10` | Đã sửa (F13): `V1`–`V29`; thiếu V17/V19 |
| `tour/AGENTS.md` gốc: còn `RefundService`, refund khi hủy departure | Đã sửa (F13): không còn refund; V16 xóa bảng; hủy departure VOID hóa đơn và **không hoàn tiền** |
| `docs/feature-audit-2026-12-02.md`: refund “Closed” | Báo cáo đó có trước đợt gỡ refund; hiện không còn `RefundMineController` |
| `docs/tech-stack.md` (bản trước): “không có frontend/WebSocket” | File hiện đã liệt kê Next.js; realtime thực tế là Supabase Realtime Broadcast phía frontend — backend không phát sự kiện, không phải Spring WebSocket/STOMP |
| `fe-tour/AGENTS.md`: token trong localStorage, admin chỉ ADMIN | Token không còn lưu; có STAFF với allow-list |
| `docs/feature-list.md` gốc: Flyway `V1`–`V9` | Đã sửa (F13): thực tế tới V29 |
| Báo cáo này (§11 mục 10, bản trước): RAG “mới là thiết kế”, không có mã/migration | Đã triển khai: V26 `support_policy_vectors`, Spring AI/pgvector/Tika trong `pom.xml`, `SupportChatService` + widget frontend |
| `docs/admin/rabbitmq-integration-plan.md`: MQ chưa xong | MQ1–MQ6 đã có code + test tập trung, nhưng chưa xác minh broker thật |
| README: email “Spring Mail after-commit” | Có outbox + RabbitMQ opt-in; mặc định không gửi qua MQ |

## 13. Checklist ảnh chụp màn hình (phục vụ báo cáo/đồ án)

- [ ] Trang chủ desktop và mobile (hero, tour nổi bật).
- [ ] Danh sách tour + bộ lọc/tìm kiếm + phân trang.
- [ ] Chi tiết tour: gallery, lịch khởi hành, số ghế còn lại, nút đặt.
- [ ] Modal chọn lịch/khách và form thông tin hành khách.
- [ ] Trang thanh toán: chọn phương thức, trạng thái VNPay/mock.
- [ ] Kết quả thanh toán thành công và hóa đơn.
- [ ] Đăng nhập/đăng ký, xác thực email, quên mật khẩu.
- [ ] Hồ sơ cá nhân và đổi mật khẩu.
- [ ] Danh sách booking của tôi + chi tiết + hủy PENDING.
- [ ] Thông báo trong ứng dụng (chuông, danh sách, đã đọc).
- [ ] Dashboard admin (thống kê, biểu đồ).
- [ ] Quản lý tour/lịch khởi hành + upload ảnh.
- [ ] Quản lý booking, payment, reconcile VNPay.
- [ ] Quản lý khách hàng, hóa đơn, khuyến mãi, đánh giá.
- [ ] Audit log và báo cáo doanh thu CSV.
- [ ] Màn hình lỗi 401/403/404 và trạng thái rỗng.
- [ ] Giao diện admin trên desktop và mobile.

## 14. Tài liệu tham khảo học thuật

1. Sommerville, I. (2016). *Software Engineering* (10th ed.). Pearson.
2. Pressman, R. S., & Maxim, B. R. (2020). *Software Engineering: A Practitioner’s Approach* (9th ed.). McGraw-Hill.
3. Fowler, M. (2002). *Patterns of Enterprise Application Architecture*. Addison-Wesley.
4. Evans, E. (2003). *Domain-Driven Design*. Addison-Wesley.
5. Newman, S. (2021). *Building Microservices* (2nd ed.). O’Reilly.
6. OWASP Foundation. *OWASP Top 10* và *OWASP ASVS*. https://owasp.org
7. Spring. *Spring Boot Reference Documentation* và *Spring Security Reference*. https://docs.spring.io
8. Vercel. *Next.js Documentation*. https://nextjs.org/docs
9. PostgreSQL Global Development Group. *PostgreSQL Documentation*. https://www.postgresql.org/docs
10. Redgate. *Flyway Documentation*. https://documentation.red-gate.com/flyway
11. VNPay. *VNPay Sandbox PAY 2.1.0 Integration Guide*. https://sandbox.vnpayment.vn/apis

## 15. Nguồn chính trong repo

- Kiến trúc/cấu hình: [`tour/pom.xml`](../tour/pom.xml), [`tour/src/main/resources/application.properties`](../tour/src/main/resources/application.properties), [`fe-tour/package.json`](../fe-tour/package.json).
- Bảo mật/phân quyền: [`SecurityConfig.java`](../tour/src/main/java/com/j2ee/tour/security/SecurityConfig.java), [`JwtService.java`](../tour/src/main/java/com/j2ee/tour/security/JwtService.java), [`RateLimitFilter.java`](../tour/src/main/java/com/j2ee/tour/security/RateLimitFilter.java).
- Nghiệp vụ: [`BookingService.java`](../tour/src/main/java/com/j2ee/tour/service/BookingService.java), [`TourDepartureService.java`](../tour/src/main/java/com/j2ee/tour/service/TourDepartureService.java), [`PaymentService.java`](../tour/src/main/java/com/j2ee/tour/service/PaymentService.java), [`VnpayPaymentService.java`](../tour/src/main/java/com/j2ee/tour/service/VnpayPaymentService.java).
- Schema: [`db/migration/`](../tour/src/main/resources/db/migration), đặc biệt `V2`, `V4`, `V5`, `V6`, `V12`, `V16`, `V23`, `V25`, `V26`, `V28`, `V29`.
- Giao diện: [`fe-tour/app/`](../fe-tour/app), [`fe-tour/lib/`](../fe-tour/lib), [`fe-tour/components/`](../fe-tour/components).
- Kiểm thử/CI: [`tour/src/test/`](../tour/src/test), [`fe-tour` test files](../fe-tour), [`.github/workflows/ci.yml`](../.github/workflows/ci.yml).
- Bằng chứng vận hành: [`docs/security/production-verification-2026-12-02.md`](security/production-verification-2026-12-02.md), [`docs/feature-audit-2026-12-02.md`](feature-audit-2026-12-02.md), [`docs/realtime-seat-availability.md`](realtime-seat-availability.md).
