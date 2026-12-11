"use client";

import { useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { ApiError, cancelEmailChange, getProfile, requestEmailChange, requestEmailChangeProof, resendEmailChange } from "@/lib/api";
import { clearSession, ensureSession, getStoredSession } from "@/lib/auth";
import { publishFlash } from "@/lib/flash";
import type { Profile } from "@/lib/types";
import { EmailChangeView } from "./email-change-view";

export function EmailChange({ profile, onUpdated }: { profile: Profile; onUpdated: (profile: Profile) => void }) {
  const router = useRouter();
  const busyRef = useRef(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  async function run(action: () => Promise<void>, message: string, reload: boolean) {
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
      await action();
      if (getStoredSession()?.account.id !== accountId) return;
      if (reload) {
        try {
          const updated = await getProfile(session.accessToken);
          if (getStoredSession()?.account.id !== accountId) return;
          onUpdated(updated);
        } catch (err) {
          if (getStoredSession()?.account.id !== accountId) return;
          if (err instanceof ApiError && err.status === 401) {
            clearSession();
            router.replace("/login?next=%2Faccount%2Fprofile");
            return;
          }
          setNotice(`${message} Refresh the page to see the latest status.`);
          publishFlash(message);
          return;
        }
      }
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
    onProof={() => { void run(requestEmailChangeProof, "If your current email is eligible, a verification code has been sent.", false); }}
    onRequest={(newEmail, credential) => {
      void run(
        () => requestEmailChange(profile.passwordSet ? { newEmail, currentPassword: credential } : { newEmail, emailProof: credential }),
        "Check your new email for a confirmation link.", true,
      );
    }}
    onResend={() => { void run(resendEmailChange, "A new confirmation link has been requested.", true); }}
    onCancel={() => { void run(cancelEmailChange, "Your email change has been cancelled.", true); }}
  />;
}
