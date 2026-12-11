# P1 auth and profile performance

## Results and measurement
- The prior audited successful request/resend/cancel path contained one mutation followed by one serial profile GET: **2 action requests** per operation, excluding session validation and retries. The new path consumes the mutation's server-returned pending-email state: **1 action request** by source inspection. A mocked API test observed **3 POSTs for 3 actions** and checks their returned states; the old count is audit/source evidence, not a measured browser baseline.
- Expected: eliminating one serial round trip reduces action-to-feedback time. No browser waterfall, latency, CPU, render-count, or production measurement was collected; the size of the user-visible improvement is unknown.
- Phone validity uses the same `libphonenumber-js/max` validator, memoized by phone input and reused for inline and profile validation. Its speedup was not benchmarked.

## Safety and behavior
- Mutations return pending state from the locked account; credential verification, uniqueness checks, verify-before-change and session invalidation remain server-authoritative. The existing account-switch guard remains. Deploy the backend response contract before the frontend.
- Reviewed `ensureSession()` calls: retained the existing freshness window, in-flight coalescing, action checks and authenticated profile loading; removing checks would not establish a measured improvement and could weaken session handling. Existing loading screens remain where authentication or profile data is required.
- The registration verification watchdog keeps a slow request single-flight and shows its eventual success or failure; retry becomes available only after failure settles. A server-side success after a transport timeout remains inherently ambiguous, so the invalid-token guidance directs users to check their profile.

## Verification and limitations
- Frontend: `npm.cmd test` — 68 files, 413 tests passed; `npx.cmd --no-install tsc --noEmit --incremental false` and focused ESLint passed.
- Backend offline focused tests: `EmailChangeControllerTest,EmailChangeServiceTest,EmailChangeMailDispatchTest,FreshEmailChangeDeliveryTest` — 17 passed.
- No live browser interaction, isolated PostgreSQL concurrency, or end-to-end mail delivery was tested. Existing secure-email-change report limitations still apply. No global timeout, security policy, real environment files or production data were changed.
