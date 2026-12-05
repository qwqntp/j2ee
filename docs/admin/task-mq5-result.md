# MQ5 — in-app notification UI (frontend)

## Implemented
- `lib/notifications.ts`: `InAppNotification`, cookie-only typed wrappers for list/unread-count/
  mark-read/mark-all (`no-store` reads, `allowEmpty` PATCHes, optional abort signals), plus pure
  helpers `formatUnreadCount`, `formatRelativeTime`, `notificationHref`, `notificationsPath`,
  `notificationVisual`. Future timestamps are clamped to "Just now". All hrefs come from validated
  resource type/id; console bookings go to `/admin/bookings`, never a detail route.
- `lib/use-notifications.ts`: one lifecycle per mounted surface — optional 30s poll (`poll: false`
  on history, which already sits under a polling header bell) only while the tab is visible,
  refresh on focus/visibility/open in the bell, per-kind in-flight dedupe, aborts on unmount/logout
  via `registerUserRequest` + `registerPerUserCleanup`, optimistic mark-one/mark-all with re-sync
  on failure, and failed polls that never throw or sign out. Mark-all is allowed when the stored
  count is stale as long as a loaded item is unread.
- `components/notifications/`: reusable bell (accessible button, `useId` panel, 99+ badge hidden
  from screen readers and filled `forest` for AA-contrast white text, `aria-atomic` polite count-only
  live status, `inert` when closed so the panel is not focusable while keeping its 180ms exit,
  latest six items, skeletons/empty/error, mark-all + view-all footer, outside-pointer/Escape close
  with focus return, natural tab order), item, icons and paged history (12/page, buttons for
  pagination, retry, per-item and bulk read). Bell and history derive a displayed count of
  `max(polled unread, loaded unread items)` so a failed count fetch cannot say "All caught up"
  while unread items are visible; decrement/reset still use the polled count. Items are min 44px;
  panel is `min(22rem, calc(100vw - 5rem))` so it stays on screen beside the mobile menus, 22rem max
  on desktop, 70vh capped, 180ms transition in `app/globals.css` with the existing reduced-motion rule.
- Pages: customer `/(public)/account/notifications` (metadata, bookings-style hero, Suspense +
  `AccountSessionBoundary`) and admin `/admin/notifications` (`instant = false`, metadata,
  `useAdminAccess()` + `AdminPageHeading`). Both use the shared history.
- Integration: exactly one bell per header, keyed by `account.id`, in `site-header.tsx`
  (customer) and `admin-topbar.tsx` (console). The public right-side wrapper holds the bell,
  the desktop account cluster and the mobile menu, so mobile is `logo | [bell + menu]` aligned
  right and desktop is `logo | nav | [bell + account]`; one shared history for both roles.
- Navigation/permissions: `Notifications` added to `ADMIN_SECTIONS` (OPERATIONS, bell icon) and
  `canAccessAdminPage` now allows `ROLE_STAFF` on `/admin/notifications`; existing assertions kept
  and extended. Added bell/bell-off/credit-card/alert/close icons without new dependencies.

## Verification (real output)
- `npm.cmd test -- lib/notifications.test.ts lib/admin-navigation.test.ts lib/admin-page-access.test.tsx`
  → 3 test files passed, 31 tests passed, 0 failed (includes the new future-timestamp case).
- `npm.cmd test` → 61 test files passed, 344 tests passed, 0 failed.
- `npx.cmd tsc --noEmit` → exit 0, no diagnostics.
- `npm.cmd run lint` → exit 0, no warnings or errors.
- `npm.cmd` was used because PowerShell blocks `npm.ps1` on this machine.
- No `npm run build`, backend tests or `.env` reads were performed. After an accidental
  branch switch committed stash conflict markers into seven MQ5 files, those files were restored
  from the clean parent commit `ce4874a`; nothing was committed or pushed.

## Limitations / manual checks
- No backend, broker or database was available, so live endpoints, real unread counts, CSRF
  cookies and role-scoped data were not exercised end to end.
- Vitest runs in Node without jsdom; closed-panel `inert`, dropdown keyboard/pointer behavior,
  animation, the mobile `bell + menu` header arrangement and visual forest/ivory styling need a
  browser check with a running backend.
- The admin console list has no per-booking detail route by design; booking notifications open
  `/admin/bookings` instead of a filtered/deep-linked view.
- Bell/history display the server-provided title/message verbatim; no reset links or payment
  details are constructed client-side.
