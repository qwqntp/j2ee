"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";
import { getAdminRecheckAt } from "@/lib/admin-session";
import { canAccessAdminPage, consoleHome, hasConsoleAccess, isConsoleRole } from "@/lib/admin-permissions";
import { ensureSession, getStoredSession, useSession } from "@/lib/auth";
import type { Account, AuthSession } from "@/lib/types";

type AdminAccess = {
  account: Account;
  getSession: () => Promise<AuthSession | null>;
};

const AdminAccessContext = createContext<AdminAccess | null>(null);

export function useOptionalAdminAccess() {
  return useContext(AdminAccessContext);
}

export function useAdminAccess() {
  const access = useOptionalAdminAccess();
  if (!access) throw new Error("Admin access requires AdminGate.");
  return access;
}

/**
 * A validated session stays reusable for the same account inside the recheck
 * window. Stored session objects are rebuilt on every validation (fresh
 * account payload, possibly rotated CSRF token), so freshness keys on the
 * account id, never on object identity.
 */
export function isFreshAdminValidation(
  validated: AuthSession,
  current: AuthSession | null,
  recheckAt: number,
  now: number,
): boolean {
  return current !== null && validated.account.id === current.account.id && now < recheckAt;
}

export const ADMIN_ACCESS_CHECK_TIMEOUT_MS = 10_000;

export function isAdminGateChecking(
  session: AuthSession | null | undefined,
  stored: AuthSession | null,
): boolean {
  return session === undefined || (session !== null && stored !== null && session.account.id !== stored.account.id);
}

/** Staff landing on the admin root go to their console home, not a permission dead end. */
export function adminRootRedirect(role: string | null | undefined, pathname: string | null): string | null {
  if (!pathname) return null;
  const path = pathname.replace(/\/+$/, "");
  if (path !== "/admin") return null;
  return isConsoleRole(role) && !canAccessAdminPage(role, path) ? consoleHome(role) : null;
}

export function AdminGate({ children }: { children: React.ReactNode }) {
  const [session, setSession] = useState<AuthSession | null | undefined>(undefined);
  const [checkTimedOut, setCheckTimedOut] = useState(false);
  const [retryKey, setRetryKey] = useState(0);
  const pathname = usePathname();
  const router = useRouter();
  const stored = useSession();
  const storedAccountId = stored?.account.id;
  const checking = isAdminGateChecking(session, stored);
  const [wasChecking, setWasChecking] = useState(checking);
  if (checking !== wasChecking) {
    setWasChecking(checking);
    if (!checking) setCheckTimedOut(false);
  }
  const validation = useRef<{ session: AuthSession | null; recheckAt: number } | null>(null);

  const validate = useCallback(async () => {
    const cached = validation.current;
    const current = getStoredSession();
    if (cached && !current) {
      validation.current = { session: null, recheckAt: 0 };
      setSession(null);
      return null;
    }
    if (cached?.session && isFreshAdminValidation(cached.session, current, cached.recheckAt, Date.now())) {
      return cached.session;
    }

    const next = await ensureSession();
    validation.current = {
      session: next,
      recheckAt: next ? getAdminRecheckAt(next.accessToken, Date.now()) : 0,
    };
    setSession(next);
    return next;
  }, []);

  useEffect(() => {
    void validate();
    // Account switches must revalidate; a same-account CSRF rotation must not.
  }, [storedAccountId, validate]);

  const getSession = useCallback(async () => {
    const current = await validate();
    return current && hasConsoleAccess(current, getStoredSession()) ? current : null;
  }, [validate]);

  useEffect(() => {
    if (!checking) return;
    const timer = setTimeout(() => setCheckTimedOut(true), ADMIN_ACCESS_CHECK_TIMEOUT_MS);
    return () => clearTimeout(timer);
  }, [checking, retryKey]);

  const redirect = session && !checking ? adminRootRedirect(session.account.roleName, pathname) : null;
  useEffect(() => {
    if (redirect) router.replace(redirect);
  }, [redirect, router]);

  const retryCheck = useCallback(() => {
    setCheckTimedOut(false);
    setRetryKey((key) => key + 1);
    void validate();
  }, [validate]);

  if (redirect) {
    return (
      <main className="admin-access">
        <p className="admin-notice" role="status">Redirecting…</p>
      </main>
    );
  }

  return (
    <AdminGateContent session={session} stored={stored} getSession={getSession}
      timedOut={checkTimedOut && checking} onRetry={retryCheck}>
      {children}
    </AdminGateContent>
  );
}

// Keep the permission states testable without a browser or new DOM-test dependencies.
export function AdminGateContent({ session, stored, getSession, timedOut = false, onRetry, children }: {
  session: AuthSession | null | undefined;
  stored: AuthSession | null;
  getSession: AdminAccess["getSession"];
  timedOut?: boolean;
  onRetry?: () => void;
  children: React.ReactNode;
}) {
  if (isAdminGateChecking(session, stored)) {
    if (timedOut) {
      return (
        <main className="admin-access">
          <div role="alert" className="admin-panel w-full max-w-md p-6">
            <h1 className="text-2xl font-semibold">Could not verify admin access</h1>
            <p className="mt-2 text-sm leading-6 text-muted">
              Checking your session took too long. Check your connection and try again, or sign in again.
            </p>
            <div className="mt-4 flex flex-wrap gap-2">
              {onRetry ? <button type="button" className="btn-primary" onClick={onRetry}>Retry</button> : null}
              <Link href="/login?next=/admin" className="btn-secondary">Sign in again</Link>
            </div>
          </div>
        </main>
      );
    }
    return (
      <main className="admin-access">
        <p className="admin-notice" role="status">Checking admin access…</p>
      </main>
    );
  }

  if (!session || !stored) {
    return (
      <main className="admin-access">
        <div className="admin-panel w-full max-w-md p-6">
          <p className="font-display text-lg text-forest">Hành Trình</p>
          <h1 className="mt-3 text-2xl font-semibold">Admin sign-in required</h1>
          <p className="mt-2 text-sm leading-6 text-muted">
            Sign in with an administrator or staff account to access the workspace.
          </p>
          <Link href="/login?next=/admin" className="btn-primary mt-4">
            Sign in
          </Link>
        </div>
      </main>
    );
  }

  if (!isConsoleRole(session.account.roleName) || !hasConsoleAccess(session, stored)) {
    return (
      <main className="admin-access">
        <div role="alert" className="admin-panel w-full max-w-md p-6">
          <h1 className="text-2xl font-semibold">Workspace access required</h1>
          <p className="mt-2 text-sm leading-6 text-muted">This account does not have permission to access the workspace.</p>
          <Link href="/" className="btn-secondary mt-4">Back to Hành Trình</Link>
        </div>
      </main>
    );
  }

  return (
    <AdminAccessContext value={{ account: session.account, getSession }}>
      {children}
    </AdminAccessContext>
  );
}
