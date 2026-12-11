"use client";

import { useSearchParams } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { verifyEmailChange } from "@/lib/api";
import { clearSession, signOut } from "@/lib/auth";
import { confirmEmailChange, type EmailChangeVerificationState } from "@/lib/email-change-verification";
import { publishFlash } from "@/lib/flash";
import { EmailChangeVerificationView } from "./email-change-verification-view";

export function VerifyEmailChange() {
  const token = useSearchParams().get("token")?.trim() ?? "";
  return <Verification token={token} key={token} />;
}

function Verification({ token }: { token: string }) {
  const [state, setState] = useState<EmailChangeVerificationState>({ kind: "verifying" });
  const inFlight = useRef(false);
  const completed = useRef(false);
  const begin = useCallback(async () => {
    if (inFlight.current || completed.current) return;
    inFlight.current = true;
    setState({ kind: "verifying" });
    const result = await confirmEmailChange(token, {
      verify: verifyEmailChange, signOut, clearSession, toast: publishFlash,
    });
    if (result.kind === "success") completed.current = true;
    inFlight.current = false;
    setState(result);
  }, [token]);

  useEffect(() => { void begin(); }, [begin]);
  return <EmailChangeVerificationView state={state} onRetry={() => { void begin(); }} />;
}
