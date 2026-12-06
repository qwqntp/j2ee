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
    <section className="shell max-w-6xl py-10 sm:py-14 lg:py-16">
        <header className="relative mb-10 flex flex-wrap items-end justify-between gap-4 overflow-hidden border-b border-forest/20 pb-6">
          <svg aria-hidden="true" viewBox="0 0 200 120" className="pointer-events-none absolute -right-10 -top-16 hidden w-56 text-sage/35 sm:block" fill="none" stroke="currentColor">
            <path d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
            <path transform="translate(101 75) scale(0.72) translate(-101 -75)" d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
            <path transform="translate(101 75) scale(0.44) translate(-101 -75)" d="M100 8 C150 8 190 44 190 84 C190 116 156 140 106 142 C56 144 14 118 12 80 C10 44 50 8 100 8Z" />
          </svg>
          <div className="relative">
            <p className="eyebrow text-terracotta">Your account</p>
            <h1 className="mt-3 font-display text-4xl tracking-tight text-forest-deep sm:text-5xl">Account settings</h1>
            <p className="mt-3 max-w-xl text-[15px] leading-7 text-muted">Manage your personal details, security and connected accounts.</p>
          </div>
          <p className="relative hidden text-right text-xs leading-5 text-muted md:block">
            <span className="eyebrow block text-muted">Personal dossier</span>
            <span className="mt-1 block">Details · Security · Connected accounts</span>
          </p>
        </header>
        <Suspense fallback={<ProfileSkeleton />}>
          <AccountSessionBoundary fallback={<ProfileSkeleton />}>
            <AccountProfile />
          </AccountSessionBoundary>
        </Suspense>
    </section>
  );
}
