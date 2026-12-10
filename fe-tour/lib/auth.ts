"use client";

import {
  ApiError,
  getMe,
  googleSignIn as apiGoogleSignIn,
  login as apiLogin,
  logout as apiLogout,
  refresh as apiRefresh,
  register as apiRegister,
} from "./api";
import {
  clearSession as clearStoredSession,
  getStoredSession,
  saveSession as saveStoredSession,
  updateStoredAccount,
  useSession,
} from "./session";
import type { Account, AuthSession } from "./types";

export { getStoredSession, useSession };

let sessionCheck: Promise<AuthSession | null> | null = null;
let sessionEpoch = 0;
let validatedAccountId: number | null = null;
let validatedAt = 0;

const SESSION_FRESH_MS = 60_000;

function markSessionValidated(accountId: number): void {
  validatedAccountId = accountId;
  validatedAt = Date.now();
}

function clearSessionValidation(): void {
  validatedAccountId = null;
  validatedAt = 0;
}

function hasFreshValidation(accountId: number): boolean {
  return validatedAccountId === accountId && Date.now() - validatedAt < SESSION_FRESH_MS;
}

export function saveSession(session: AuthSession): void {
  sessionEpoch += 1;
  sessionCheck = null;
  markSessionValidated(session.account.id);
  saveStoredSession(session);
}

export function clearSession(): void {
  sessionEpoch += 1;
  sessionCheck = null;
  clearSessionValidation();
  clearStoredSession();
}

/** Auth responses carry a legacy accessToken for API compatibility; never keep it. */
function acceptSession(response: AuthSession): AuthSession {
  const session = { accessToken: "", account: response.account, csrfToken: response.csrfToken };
  saveSession(session);
  return session;
}

export async function signIn(input: {
  username: string;
  password: string;
}): Promise<AuthSession> {
  return acceptSession(await apiLogin(input));
}

export async function signUp(input: {
  username: string;
  password: string;
  email: string;
}): Promise<AuthSession | null> {
  const response = await apiRegister(input);
  // While email verification is required the backend issues no session, so sign-up lands on the
  // verification flow instead of a session that could never be used yet.
  if (!response.accessToken) {
    return null;
  }
  return acceptSession(response);
}

export async function signInWithGoogle(idToken: string): Promise<AuthSession> {
  return acceptSession(await apiGoogleSignIn(idToken));
}

export async function signOut(): Promise<void> {
  try {
    await apiLogout();
  } finally {
    clearSession();
  }
}

export function ensureSession(): Promise<AuthSession | null> {
  if (sessionCheck) return sessionCheck;
  const stored = getStoredSession();
  if (stored && hasFreshValidation(stored.account.id)) {
    return Promise.resolve(stored);
  }
  const epoch = sessionEpoch;
  const pending = resolveSession(epoch);
  sessionCheck = pending;
  void pending.finally(() => {
    if (sessionCheck === pending) sessionCheck = null;
  });
  return pending;
}

async function resolveSession(epoch: number): Promise<AuthSession | null> {
  const stored = getStoredSession();
  if (stored) {
    try {
      const account = await getMe();
      if (epoch !== sessionEpoch) return getStoredSession();
      const updated = updateStoredAccount(stored.account.id, account);
      if (updated) markSessionValidated(updated.account.id);
      return updated;
    } catch (error) {
      if (epoch !== sessionEpoch) return getStoredSession();
      if (!isUnauthorized(error)) {
        // A timeout or outage should not sign the visitor out.
        return stored;
      }
    }
  }

  try {
    const session = await apiRefresh();
    if (epoch !== sessionEpoch) return getStoredSession();
    return acceptSession(session);
  } catch (error) {
    if (epoch !== sessionEpoch) return getStoredSession();
    // 401: the refresh cookie is gone. 403: CSRF rejected the refresh, so the
    // stored header token no longer matches the cookie. Both force a sign-in.
    if (isUnauthorized(error) || isForbidden(error)) {
      clearSession();
      return null;
    }
    return stored;
  }
}

function isUnauthorized(error: unknown): boolean {
  return error instanceof ApiError && error.status === 401;
}

function isForbidden(error: unknown): boolean {
  return error instanceof ApiError && error.status === 403;
}

export async function currentAccount(): Promise<Account | null> {
  const session = await ensureSession();
  if (!session) return null;
  try {
    return await getMe();
  } catch {
    clearSession();
    return null;
  }
}
