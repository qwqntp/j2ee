# Live seat availability with Supabase Realtime

## What it does

A visitor viewing a tour's departure dates sees the remaining-seat count update in
real time when someone else books that tour. The Reserve button also flips to
"Unavailable" as soon as the count reaches zero. The booking flow is unchanged:
the Spring Boot API remains the only writer and the only source of truth.

## Why Broadcast, not Postgres Changes

V12 (`tour/src/main/resources/db/migration/V12__security_hardening.sql`) enables RLS
with zero policies on all application tables and revokes the Data API roles'
privileges. Supabase Realtime **Postgres Changes** subscriptions run in the browser
as `anon`/`authenticated`, so they would receive nothing — and adding policies to
reverse that would undo the deliberate backend-only hardening.

**Broadcast** does not read tables. A browser joining a public channel gets messages
directly from the Realtime service. No grants, no RLS policies, no migration.

This app authenticates with its own BIGINT-account JWT system, not Supabase Auth, so
the channel is created with `config: { private: false }`.

## Setup

1. In the Supabase dashboard → **Project Settings → API → Connect**, copy the
   project URL and the **publishable** key (`sb_publishable_...`).
2. In **Realtime settings**, make sure **Allow public access** is enabled. Private
   channels require Supabase Auth JWTs, which this app does not issue.
3. Add to `fe-tour/.env.local` (never commit it):

   ```
   NEXT_PUBLIC_SUPABASE_URL=https://<project-ref>.supabase.co
   NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY=sb_publishable_...
   ```

   The legacy `NEXT_PUBLIC_SUPABASE_ANON_KEY` is accepted as a fallback until its
   2027 deprecation. If neither key is set, the feature is a no-op: the page shows
   server-rendered availability and opens no socket.

## Flow

1. `components/live-departure-seats.tsx` joins `tour:<tourId>` and listens for
   `seat-change` events. On an event it applies the new count immediately, then
   re-fetches `GET /api/tours/{id}` to reconcile with the backend.
2. After `POST /api/bookings` succeeds, `components/payment-form.tsx` calls
   `announceSeatReservation(...)`, which fetches the fresh tour, then sends one
   broadcast with the authoritative count. Sending uses Realtime's HTTP endpoint —
   the checkout tab does not hold a WebSocket open.
3. Each client also reconciles when its subscription connects, which recovers
   events missed while disconnected.

## Files

- `fe-tour/lib/realtime.ts` — client creation, public channel, message parsing, broadcast.
- `fe-tour/components/live-departure-seats.tsx` — live count + Reserve button.
- `fe-tour/components/payment-form.tsx` — announces a completed reservation.
- `fe-tour/app/(public)/tours/[id]/page.tsx` — mounts the live component.
- `fe-tour/lib/realtime.test.ts` — payload parsing tests.

## Limits

- Availability is **eventually consistent** in the browser. The API's pessimistic
  lock in `BookingService.create` remains the only guarantee against overselling;
  a client that tries to book a just-sold-out departure gets the normal 409 and
  the conflict UI.
- Public channels are unauthenticated, so anyone with the publishable key can
  send a forged count. That can only cause a temporary visual glitch — the
  reconcile fetch restores the backend value, and the API still rejects bad books.
  Do not use this channel for anything authoritative.
- A successful booking is announced even when the user chooses VNPay, because
  the seats are reserved at creation time.
- Cancellations made in admin are not broadcast; affected viewers reconcile on
  their next reconnect or reload.
