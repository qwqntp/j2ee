# Demo accounts

Quick reference for manual testing of the three application roles. These are **demo-only** credentials — do not reuse them for any real deployment.

## Logins

All five accounts use password `demo1234`. Source: `tour/src/main/resources/db/seed/dev_seed.sql` (the "Demo catalogue + sign-in-able demo accounts" section).

| Username | Email | Role | Use it for |
|---|---|---|---|
| `demo_user1` | demo1@example.com | `ROLE_USER` | Customer booking, payment, trips, ratings |
| `demo_user2` | demo2@example.com | `ROLE_USER` | Second customer (ownership/isolation checks) |
| `demo_user3` | demo3@example.com | `ROLE_USER` | Third customer |
| `demo_staff` | staff@example.com | `ROLE_STAFF` | Limited console: bookings, payments, customers, invoices, departures |
| `demo_admin` | admin@example.com | `ROLE_ADMIN` | Full admin console, catalog and account management |

The seed sets `email_verified = 1` and `status = 1` (active), so the customer accounts pass the email-verification check on `POST /api/bookings`.

## Role limits worth remembering

- `ROLE_USER` is the only role that can book for themselves. `ROLE_ADMIN` can create a booking **on behalf of another account** but not for its own account; `ROLE_STAFF` cannot book at all.
- `ROLE_STAFF` sees a restricted console (`/admin/bookings`, `/admin/payments`, `/admin/customers`, `/admin/invoices`, `/admin/departures`) and cannot manage tours, accounts, promotions or refunds.
- A rating can only be submitted from a `COMPLETED` booking, and completion is only allowed after the departure's end date.

## Verification / re-seeding

- Confirmed present in the shared development database on 2026-12-04 via `GET /api/admin/accounts` while signed in as `demo_admin`.
- The seed is **not** a Flyway migration; it is applied manually:

  ```bash
  PGPASSWORD="$SPRING_DATASOURCE_PASSWORD" psql "$SPRING_DATASOURCE_URL" \
    -f tour/src/main/resources/db/seed/dev_seed.sql
  ```

  (Strip the `jdbc:` prefix from the JDBC URL for psql.) The inserts are guarded by `WHERE NOT EXISTS`, so re-running is safe. Never run `db/quanlybantour_booking_floor.sql` on a Flyway-managed database.
