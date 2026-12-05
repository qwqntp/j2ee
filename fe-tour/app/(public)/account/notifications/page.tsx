import type { Metadata } from "next";
import { Suspense } from "react";
import { AccountSessionBoundary } from "@/components/account-session-boundary";
import { NotificationHistory, NotificationListSkeleton } from "@/components/notifications/notification-history";

export const metadata: Metadata = {
  title: "Notifications",
  description: "Booking, payment and account updates delivered to your account.",
};

export default function AccountNotificationsPage() {
  return (
    <>
      <section className="border-b border-line bg-white/50">
        <div className="shell py-14 sm:py-20">
          <div className="grid gap-8 lg:grid-cols-[1fr_0.8fr] lg:items-end">
            <div>
              <p className="eyebrow text-terracotta">Your account</p>
              <h1 className="mt-3 font-display text-5xl leading-[0.98] tracking-tight text-charcoal sm:text-6xl">
                Notifications
              </h1>
              <p className="mt-5 max-w-2xl text-lg leading-8 text-muted">
                Every booking, payment and account update in one place. Open an item to
                follow its journey, or mark everything as read when you are up to date.
              </p>
            </div>
            <p className="max-w-sm text-sm leading-6 text-muted lg:justify-self-end">
              Only updates sent to your account are shown. Nothing here can be seen by
              another signed-in visitor.
            </p>
          </div>
        </div>
      </section>

      <section className="shell py-10 sm:py-14">
        <Suspense fallback={<NotificationListSkeleton />}>
          <AccountSessionBoundary fallback={<NotificationListSkeleton />}>
            <NotificationHistory variant="customer" />
          </AccountSessionBoundary>
        </Suspense>
      </section>
    </>
  );
}
