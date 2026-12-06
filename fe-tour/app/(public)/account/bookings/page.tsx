import type { Metadata } from "next";
import { Suspense } from "react";
import { AccountBookings } from "@/components/account-bookings";
import { AccountSessionBoundary } from "@/components/account-session-boundary";
import { MyTripsSkeleton } from "@/components/skeleton";

export const metadata: Metadata = {
  title: "My bookings",
  description: "Every booking in your account, newest first, with status and order totals.",
};

export default function AccountBookingsPage() {
  return (
    <>
      <section className="border-b border-forest/15">
        <div className="shell py-14 sm:py-20">
          <div className="grid gap-8 lg:grid-cols-[1fr_0.8fr] lg:items-end">
            <div>
              <p className="eyebrow text-terracotta">Your personal travel journal</p>
              <h1 className="mt-3 font-display text-5xl leading-[0.98] tracking-tight text-forest-deep sm:text-6xl">
                Journeys I&apos;ve collected.
              </h1>
              <p className="mt-5 max-w-2xl text-lg leading-8 text-muted">
                Every departure leaves a little story behind. Here are the journeys
                you&apos;ve planned, booked and experienced with us.
              </p>
            </div>
            <div className="lg:justify-self-end">
              <svg aria-hidden="true" viewBox="0 0 240 48" className="w-56 text-forest/60" fill="none">
                <path d="M4 38 C60 10 140 44 236 16" stroke="currentColor" strokeWidth="1.5" strokeDasharray="0.1 6" strokeLinecap="round" />
                <circle cx="4" cy="38" r="3" fill="var(--color-terracotta)" />
                <circle cx="236" cy="16" r="3" fill="var(--color-forest-deep)" />
              </svg>
              <p className="mt-3 max-w-sm text-sm leading-6 text-muted">
                Your personal collection, in the order each journey joined it.
              </p>
            </div>
          </div>
        </div>
      </section>

      <section className="shell py-10 sm:py-14">
        <Suspense fallback={<MyTripsSkeleton />}>
          <AccountSessionBoundary fallback={<MyTripsSkeleton />}>
            <AccountBookings />
          </AccountSessionBoundary>
        </Suspense>
      </section>
    </>
  );
}
