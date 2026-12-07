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
      <section className="journal-ledger relative border-b border-forest/20 after:pointer-events-none after:absolute after:inset-x-0 after:bottom-1 after:h-px after:bg-forest/15 after:content-['']">
        <div className="shell py-14 sm:py-20">
          <div className="grid gap-10 lg:grid-cols-[1fr_0.72fr] lg:items-end">
            <div className="border-l border-terracotta/35 pl-5 sm:pl-7">
              <p className="eyebrow inline-block border-y border-terracotta/30 py-1.5 text-terracotta">
                Your personal travel journal
              </p>
              <h1 className="mt-4 font-display text-5xl leading-[0.98] tracking-tight text-forest-deep sm:text-6xl">
                Journeys I&apos;ve collected.
              </h1>
              <p className="mt-5 max-w-2xl text-lg leading-8 text-muted">
                Every departure leaves a little story behind. Here are the journeys
                you&apos;ve planned, booked and experienced with us.
              </p>
            </div>
            <div className="lg:justify-self-end">
              <div
                aria-hidden="true"
                className="w-60 -rotate-[2deg] border border-forest/30 p-[3px] text-forest/75 sm:w-64"
              >
                <div className="border border-forest/25 px-4 py-3.5">
                  <div className="flex items-baseline justify-between gap-3 text-[8px] font-semibold uppercase tracking-[0.22em]">
                    <span>Hành Trình</span>
                    <span>Việt Nam</span>
                  </div>
                  <p className="mt-2.5 font-display text-xl italic leading-none text-forest-deep">
                    Field journal
                  </p>
                  <p className="mt-3 border-t border-dashed border-forest/30 pt-2 text-[8px] uppercase tracking-[0.2em]">
                    A record of departures
                  </p>
                </div>
              </div>
              <p className="mt-4 max-w-sm text-sm leading-6 text-muted">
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
