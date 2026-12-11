import type { Metadata } from "next";
import { Suspense } from "react";
import { VerifyEmailChange } from "@/components/verify-email-change";

export const metadata: Metadata = {
  title: "Confirm email change",
  description: "Confirm your new account email address.",
};

export default function VerifyEmailChangePage() {
  return <section className="shell py-14 sm:py-20">
    <div className="mx-auto max-w-2xl text-center">
      <p className="eyebrow text-terracotta">Account</p>
      <h1 className="mt-3 font-display text-4xl leading-tight tracking-tight sm:text-5xl">Confirm email change.</h1>
      <p className="mx-auto mt-4 max-w-xl text-sm leading-6 text-muted">Confirm the new email address for your account.</p>
    </div>
    <div className="mt-10">
      <Suspense fallback={<p role="status" className="text-center text-sm text-muted">Loading your confirmation link…</p>}>
        <VerifyEmailChange />
      </Suspense>
    </div>
  </section>;
}
