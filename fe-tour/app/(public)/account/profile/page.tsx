import type { Metadata } from "next";
import { Suspense } from "react";
import { AccountProfile } from "@/components/account-profile";
import { AccountSessionBoundary } from "@/components/account-session-boundary";
import { ProfileSkeleton } from "@/components/skeleton";

export const metadata: Metadata = {
  title: "Profile",
  description: "Your account details, email verification status and password.",
};

export default function AccountProfilePage() {
  return (
    <section className="shell max-w-6xl py-10 sm:py-14">
        <header className="mb-8">
          <h1 className="font-display text-3xl tracking-tight text-charcoal sm:text-4xl">Account settings</h1>
          <p className="mt-2 text-sm leading-6 text-muted">Manage your personal details, security and connected accounts.</p>
        </header>
        <Suspense fallback={<ProfileSkeleton />}>
          <AccountSessionBoundary fallback={<ProfileSkeleton />}>
            <AccountProfile />
          </AccountSessionBoundary>
        </Suspense>
    </section>
  );
}
