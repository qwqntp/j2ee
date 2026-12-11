"use client";

import type { FormEvent } from "react";

type Props = {
  currentEmail: string | null;
  pendingEmail: string | null;
  passwordSet: boolean;
  googleLinked: boolean;
  busy: boolean;
  error?: string | null;
  notice?: string | null;
  onRequest: (email: string, password: string) => void;
  onResend: () => void;
  onCancel: () => void;
  onProof: () => void;
};

/** Presentation only; the caller supplies the authenticated actions. */
export function EmailChangeView({
  currentEmail, pendingEmail, passwordSet, googleLinked, busy,
  error, notice, onRequest, onResend, onCancel, onProof,
}: Props) {
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    onRequest(String(data.get("email") ?? "").trim(), String(data.get("credential") ?? ""));
    const credential = event.currentTarget.elements.namedItem("credential");
    if (credential instanceof HTMLInputElement) credential.value = "";
  }

  return (
    <section aria-labelledby="change-email-heading" className="border-t border-forest/15 pt-6">
      <h3 id="change-email-heading" className="font-semibold text-forest-deep">Change email address</h3>
      <p className="mt-2 break-all text-sm text-muted">Current email: {currentEmail || "No email address"}</p>
      {pendingEmail ? (
        <div className="mt-4 border-l-2 border-terracotta bg-white/40 px-4 py-3">
          <p className="text-sm font-medium text-charcoal">Pending verification</p>
          <p className="mt-1 break-all text-sm text-muted">{pendingEmail}</p>
          <p className="mt-1 text-sm text-muted">Your current email stays unchanged until the new address is confirmed.</p>
          <div className="mt-3 flex flex-wrap gap-3">
            <button type="button" disabled={busy} onClick={onResend} className="btn-secondary">Resend link</button>
            <button type="button" disabled={busy} onClick={onCancel} className="btn-secondary">Cancel change</button>
          </div>
        </div>
      ) : null}
      {passwordSet || googleLinked ? (
        <form onSubmit={submit} className="mt-5 space-y-4">
          <div>
            <label htmlFor="change-email-address" className="label">New email address</label>
            <input id="change-email-address" name="email" type="email" required maxLength={255}
              autoComplete="email" disabled={busy} className="folio-field mt-2" />
          </div>
          {passwordSet ? <div>
            <label htmlFor="change-email-password" className="label">Current password</label>
            <input id="change-email-password" name="credential" type="password" required
              autoComplete="current-password" disabled={busy} className="folio-field mt-2" />
          </div> : <div>
            <p className="text-sm text-muted">Confirm your identity with a code sent to your current verified email address.</p>
            <button type="button" disabled={busy} onClick={onProof} className="btn-secondary mt-3">Send code</button>
            <label htmlFor="change-email-proof" className="label mt-4 block">Verification code</label>
            <input id="change-email-proof" name="credential" required autoComplete="one-time-code"
              disabled={busy} className="folio-field mt-2" />
          </div>}
          <button type="submit" disabled={busy} className="btn-primary">Request email change</button>
        </form>
      ) : (
        <p className="mt-5 text-sm text-muted">A sign-in method is required to change your email.</p>
      )}
      {error ? <p role="alert" className="mt-4 text-sm text-terracotta">{error}</p> : null}
      {notice ? <p role="status" className="mt-4 text-sm text-forest">{notice}</p> : null}
    </section>
  );
}
