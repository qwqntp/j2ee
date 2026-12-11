"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { ApiError, cancelEmailChange, requestEmailChange, requestEmailChangeProof, resendEmailChange, type PendingEmailState } from "@/lib/api";
import { clearSession, ensureSession, getStoredSession } from "@/lib/auth";
import { publishFlash } from "@/lib/flash";
import type { Profile } from "@/lib/types";
import { EmailChangeView } from "./email-change-view";

export function EmailChange({ profile, onUpdated }: { profile: Profile; onUpdated: (profile: Profile) => void }) {
  const router = useRouter();
  const busyRef = useRef(false);
  const profileRef = useRef(profile);
  useEffect(() => { profileRef.current = profile; }, [profile]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  async function run(action: () => Promise<void | PendingEmailState>, message: string) {
    if (busyRef.current) return;
    busyRef.current = true;
    setBusy(true);
    setError(null);
    setNotice(null);
    let accountId: number | undefined;
    try {
      const session = await ensureSession();
      if (!session) {
        router.replace("/login?next=%2Faccount%2Fprofile");
        return;
      }
      accountId = session.account.id;
      if (getStoredSession()?.account.id !== accountId) return;
      const updated = await action();
      if (getStoredSession()?.account.id !== accountId) return;
      if (updated) onUpdated({ ...profileRef.current, pendingEmail: updated.pendingEmail });
      setNotice(message);
      publishFlash(message);
    } catch (err) {
      if (accountId !== undefined && getStoredSession()?.account.id !== accountId) return;
      if (err instanceof ApiError && err.status === 401) {
        clearSession();
        router.replace("/login?next=%2Faccount%2Fprofile");
        return;
      }
      setError(err instanceof ApiError ? err.message : "Could not complete the request. Please try again.");
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  return <EmailChangeView
    currentEmail={profile.email}
    pendingEmail={profile.pendingEmail ?? null}
    passwordSet={profile.passwordSet}
    googleLinked={profile.googleLinked}
    busy={busy}
    error={error}
    notice={notice}
    onProof={() => { void run(requestEmailChangeProof, "If your current email is eligible, a verification code has been sent."); }}
    onRequest={(newEmail, credential) => {
      void run(
        () => requestEmailChange(profile.passwordSet ? { newEmail, currentPassword: credential } : { newEmail, emailProof: credential }),
        "Check your new email for a confirmation link.",
      );
    }}
    onResend={() => { void run(resendEmailChange, "A new confirmation link has been requested."); }}
    onCancel={() => { void run(cancelEmailChange, "Your email change has been cancelled."); }}
  />;
}
