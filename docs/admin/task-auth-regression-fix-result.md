# CSRF and authenticated mutations: investigation and fix

## Status

**The missing-cookie failure was reproduced and fixed in an isolated real-browser test.** The prior partial fixes did not address its cause. No deployed browser flow was exercised and no production or shared database was accessed.

## Root cause

The JWT filter reconstructs authentication on every stateless request. Spring Security's session-management filter treats this as a new authentication and invokes the default `CsrfAuthenticationStrategy`. When a CSRF cookie exists, that strategy calls the repository with a null token, emitting `Set-Cookie: XSRF-TOKEN=; Path=/api; Max-Age=0`. Thus the frontend's `GET /api/auth/me` session restoration deletes the cookie that login just issued. The browser then sends the cached CSRF header and access cookie, but no CSRF cookie, on the first mutation; the CSRF filter correctly returns 403. It may issue a different CSRF cookie on that rejected request, which still does not match the frontend header.

The centralized fix in `SecurityConfig` replaces only the CSRF session-authentication strategy with `NullAuthenticatedSessionStrategy`. This avoids treating each reconstructed JWT as a fresh login. `AuthController.withCookie` still generates and issues a new CSRF token on actual login, registration with a session, Google login, refresh and successful password change; logout still clears it. CSRF validation, cookie attributes and role matchers remain enabled and unchanged.

## Real-browser verification

An isolated Spring Boot/Tomcat test server used the project's real security chain, cookie repository, JWT filter and controllers, with synthetic ADMIN identity and mocked service dependencies. No database, real accounts or secrets were used. A synthetic browser page followed login, `/api/auth/me`, profile update, account update, password change and another profile update; it did not exercise the actual Next.js UI.

* **Before:** login returned all three `Set-Cookie` headers; `/api/auth/me` returned the CSRF deletion header; profile PUT had access cookie and CSRF header but no CSRF cookie and returned 403. Account PUT and password POST also returned 403.
* **After**, using a fresh browser host/session: login **200**, `/api/auth/me` **200** with no CSRF deletion, profile PUT **200**, ADMIN account PUT **200**, password POST **200**, and subsequent profile PUT **200** using the rotated token. The browser supplied the CSRF cookie on the protected mutations. The password response issued fresh auth and CSRF cookies. The temporary browser-test server and its synthetic page were removed afterwards.
* These results verify actual Chromium cookie handling and the real filter chain with mocked services; they do not verify database persistence, the full Next.js interface, another browser, or deployment-specific proxies and cookie policies.

## Earlier related changes

1. **Different cookie lifetimes.** `HeaderCsrfTokenRepository` issued a session cookie without `Max-Age`, whereas `AuthCookieService` issues a persistent refresh cookie. A browser that discards session cookies while retaining persistent cookies can leave a refresh session without its CSRF cookie. The repository now uses the configured refresh-token TTL for the CSRF cookie; deletion remains `Max-Age=0` at `/api`, with the same Secure and SameSite attributes. This is not an explanation for the reported fresh incognito case.
2. **Stale cross-tab session restoration.** An outstanding `ensureSession()` read the old local session before `/api/auth/me` and wrote it back afterwards. A second tab could rotate the CSRF token during that request, only for the first tab to overwrite it with the old value. A targeted test reproduced that overwrite before the change. `session.ts` now rereads shared storage when applying `/me`, preserves the latest token, and does not resurrect a logged-out or switched account.

Auth cookies remain HttpOnly; CSRF remains a cookie/header double-submit check. No security matcher, role authorization, CSRF exemption, VNPay ownership check, or endpoint-specific bypass was changed. The existing CSRF cookie remains readable and uses the existing Secure/SameSite configuration and `/api` path. The client still sends its CSRF header from shared local storage.

## Tests and verification

* **Backend:** `mvnw.cmd -o "-Dtest=HeaderCsrfTokenRepositoryTest,CsrfProtectionTest,SecurityConfigTest,AuthControllerTest,StaffRouteSecurityTest" "-Dspring.config.import=optional:classpath:/absent.properties" test` — 342 tests passed, no failures/errors/skips. Spring configuration import was overridden to avoid environment-file imports; these tests do not contact a database.
* **Frontend:** `npm.cmd test` — 53 files, 283 tests passed. Earlier in this work, `npx.cmd tsc --noEmit --incremental false` and `npm.cmd run lint` also exited 0.
* A cookie-lifetime test failed before the repository change and passed after it. A multi-tab `/me` synchronization test failed before the session change and passed after it. Another test covers a concurrent logout.
* A new MockMvc regression test failed before the central fix because `/api/auth/me` emitted a deletion header and passed after it. Existing tests cover missing/wrong CSRF credentials, rotation and authorization. MockMvc does not replace the real-browser verification above.
* The full backend suite was not run: repository integration tests require PostgreSQL, and contacting a shared database was prohibited. No real payment flow or VNPay change was attempted.

## Remaining limitations

* The fix must be deployed and verified in the real environment; local synthetic tests do not establish its deployment configuration or production database behavior.
* `ensureSession()` is single-flight only within one JavaScript context. Simultaneous refreshes in separate tabs can still race refresh-token rotation; the tests cover an in-flight `/me` overlapping a token rotation, not two actual simultaneous refreshes.
* CSRF cookie and local-storage values can still diverge if independent auth responses complete out of order or if the browser blocks a cookie. Requests continue to fail closed rather than bypass CSRF.
