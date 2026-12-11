import Link from "next/link";
import type { EmailChangeVerificationState } from "@/lib/email-change-verification";

export function EmailChangeVerificationView({ state, onRetry }: {
  state: EmailChangeVerificationState;
  onRetry: () => void;
}) {
  if (state.kind === "verifying") {
    return <div role="status" className="mx-auto max-w-xl border border-line bg-white p-8 text-center">
      <h2 className="font-display text-3xl">Confirming your email change…</h2>
      <p className="mt-3 text-sm text-muted">Keep this page open.</p>
    </div>;
  }
  if (state.kind === "success") {
    return <div role="status" className="mx-auto max-w-xl border border-line bg-white p-8 text-center">
      <p className="eyebrow text-terracotta">Email address changed</p>
      <h2 className="mt-2 font-display text-3xl">Your new email is confirmed.</h2>
      <p className="mt-3 text-sm text-muted">For your security, please sign in again.</p>
      <Link href="/login" className="btn-primary mt-6">Sign in</Link>
    </div>;
  }
  return <div className="mx-auto max-w-xl border border-line bg-white p-8">
    <div role="alert">
      <h2 className="font-display text-3xl">We could not confirm this change.</h2>
      <p className="mt-3 text-sm text-muted">{state.message}</p>
    </div>
    <div className="mt-6 flex flex-wrap gap-3">
      {state.retryable ? <button type="button" onClick={onRetry} className="btn-primary">Try again</button> : null}
      <Link href="/account/profile" className="btn-secondary">Open your profile</Link>
      <Link href="/login" className="btn-secondary">Sign in</Link>
    </div>
  </div>;
}
