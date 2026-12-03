# Toast and phone validation result

## Changes

- The root-mounted shared flash store supports multiple notifications, individual dismissal, success/error/warning/info variants and optional descriptions. Existing callers continue to publish success messages without changing their API. Session storage retains messages through client navigation and reloads.
- Toasts use an ivory surface, forest accents, status symbols, close buttons, progress indicators and 250 ms entrance/exit motion. The timer pauses while hovered or keyboard-focused; reduced-motion preferences disable animation. Success lasts four seconds, info five, warning seven and error eight.
- The profile form no longer duplicates ordinary profile and password success messages in persistent inline notices; the important email-verification notice remains.
- Ordinary action confirmations in console bookings, accounts, ratings, refunds, promotions, tours and catalog now use the shared toast, as does the payment transaction-copy confirmation. Errors, payment reconciliation details, cache-refresh failures, cancellation consequences and temporary-password instructions remain persistent.
- Phone validation uses `libphonenumber-js/max` in the frontend and Google's libphonenumber in the backend, with Vietnam as the default region. Profile, checkout travelers, admin booking travelers and admin guide forms validate on blur and submission. Six backend request types covering customers, profiles, travelers, booking travelers, guides and invoices validate independently.
- Empty, null and whitespace-only values are optional. Nonblank values must be valid numbers and may contain spaces, parentheses, hyphens and periods; international numbers require a leading `+` and country code. Letters and incomplete numbers are rejected. Nonblank input is limited to 20 characters after trimming. Backend request objects trim outer whitespace and convert blank values to null; they deliberately preserve domestic formatting and separators for compatibility with existing consumers. Existing records are not changed.

## Verification

- Frontend: `npm test` passed 58 files / 310 tests; `npm run lint` and `npx tsc --noEmit` exited successfully. Six wiring checks inspect the console components; they are not a substitute for interaction tests.
- Frontend production build: `npm run build` succeeded in a separate copy without environment files.
- Backend: `mvnw.cmd -Dtest=PhoneValidationTest test` passed 3 tests, including a standalone MockMvc request asserting HTTP 400 with a `phone` field error. `mvnw.cmd -DskipTests package` succeeded.
- Full backend `mvnw.cmd test` was attempted from an environment-file-free copy with the datasource pointed at an intentionally unavailable local port, not a shared database. Database integration tests could not initialize and the run timed out after 120 seconds; the full suite is **not verified**.
- Browser: on a temporary local-only test route, a warning notification and its description appeared and remained visible after client-side navigation to `/login`.
- Browser retest with the real login/profile UI and a disposable mock API: submitting test credentials redirected to `/account/profile` and displayed the welcome toast. On profile, `090abc1234` showed an inline error on blur; submitting `123` produced an error and captured **zero** profile PUT requests. `0901234567`, `+84901234567`, and `+1 (202) 555-0123` saved against the mock API and displayed a toast.
- Browser toast inspection at 1536×730 reported `toast-in`, 0.25 s duration, 14 px radius, ivory background, z-index 10000 and a 4 s countdown. Hovering paused the progress animation and kept the toast visible beyond 4.5 s; it disappeared after the pointer left. At 320×700 with reduced motion, its bounds were `[16, 604, 304, 684]` and both toast and progress animations were `none`.
- Browser staff-console test using the disposable mock API: the booking dialog showed a phone error on blur; an invalid submission produced zero booking POSTs. A valid test booking closed the dialog and displayed `Booking TEST-ONLY created.` in the root toast. Focusing a dismiss button reported `animation-play-state: paused` immediately, but a sustained focus-pause check timed out and remains inconclusive.

## Remaining limitations

- A dedicated isolated PostgreSQL instance is needed to run the complete backend integration suite safely. `initdb`, `pg_ctl`, `postgres` and `docker` were not found on the executable path, and `C:\Program Files\PostgreSQL` was absent. The HTTP test exercises the real profile controller in standalone MockMvc, not a running authenticated server.
- Browser login, profile and staff-booking tests used a disposable in-memory mock API, not real credentials or a production backend. Sustained keyboard-focus pause, exit animation, checkout and admin-guide phone forms, and actual backend permissions remain unverified in the browser.
- The departures editor remains open in a native modal, which sits above the root toast in the browser top layer. Its confirmations remain inline so they cannot disappear behind that dialog; a modal-aware shared toast host is needed before those messages can safely move to toasts. Payment reconciliation outcomes and failures are intentionally persistent.
- The separate Java and JavaScript phone libraries carry their own numbering-plan metadata and may diverge as versions age; update and test them together. Phone storage is not converted to E.164, to avoid changing existing data conventions.
- No backend lint tool or separate type-check command is configured; Maven compilation provides Java type checking. Frontend visual behavior and accessibility still need a full browser/device audit.
