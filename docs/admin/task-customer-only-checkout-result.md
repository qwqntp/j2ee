# Customer-only self-service checkout

## Changes

- Storefront pages remain available to all roles. Reservation links and the footer checkout link are hidden for ADMIN and STAFF; tour details show the customer-only notice.
- The checkout route checks the existing session before rendering its content. A fresh role check also occurs before submitting a booking. Guests retain the existing sign-in flow.
- `POST /api/bookings` continues to support USER self-service and ADMIN bookings for a specified account other than the administrator. The service rejects ADMIN requests without an account or with their own account, and rejects non-USER/non-ADMIN callers before changing seats. STAFF is already denied by the existing security filter.
- Unassigned bookings created by an administrator are no longer accepted. Existing bookings are not changed. No changes were made to VNPay, CSRF, session handling, or other administrative permissions.

## Verification

- Frontend Vitest: 54 files, 288 tests passed, including role-specific reservation link and checkout content tests. A temporary Vitest configuration outside the repository redirected environment-file discovery away from the project.
- Frontend `tsc --noEmit --incremental false`: passed.
- Frontend `npm run lint`: passed.
- Backend targeted booking, security, staff-route, CSRF, VNPay gateway/controller/query, and reconciliation tests: 444 passed. Spring's optional configuration import was overridden to avoid project environment files. The booking tests include customer creation and administrative booking for a selected account, and the route tests cover STAFF denial.
- The new service regression test failed before the authorization change and passed afterward.

## Remaining limitations

- PostgreSQL integration tests and an end-to-end VNPay transaction were not run: no isolated test database or gateway setup was established, and shared or production databases must not be used. The tested controller and gateway cases are not a substitute for a live transaction.
- Browser-based role and responsive checks were not performed; starting the Next.js application or its normal production build would load project environment files, which this task explicitly prohibits. The new frontend tests render components without a browser.
- STAFF receives the existing security filter's generic `403 Access denied`; ADMIN personal attempts receive the customer-only message from the booking service.
