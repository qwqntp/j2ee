import { ApiError } from "./api";

export type EmailChangeVerificationState =
  | { kind: "verifying" }
  | { kind: "success" }
  | { kind: "error"; message: string; retryable: boolean };

type Actions = {
  verify: (token: string) => Promise<void>;
  signOut: () => Promise<void>;
  clearSession: () => void;
  toast: (message: string) => void;
};

export function describeEmailChangeVerificationError(error: unknown): Extract<EmailChangeVerificationState, { kind: "error" }> {
  if (error instanceof ApiError && (error.status === 400 || error.status === 404 || error.status === 410)) {
    return { kind: "error", message: "This email change link is invalid, expired, or has already been used. Request a new link from your profile.", retryable: false };
  }
  if (error instanceof ApiError && error.status === 429) {
    return { kind: "error", message: "Too many attempts. Wait a moment and try again.", retryable: true };
  }
  if (error instanceof ApiError && error.status < 500 && error.status !== 408) {
    return { kind: "error", message: "We could not confirm this email change. Please return to your profile.", retryable: false };
  }
  return { kind: "error", message: "Could not confirm your email change. Check your connection and try again.", retryable: true };
}

export async function confirmEmailChange(token: string, actions: Actions): Promise<EmailChangeVerificationState> {
  const normalized = token.trim();
  if (!normalized) return { kind: "error", message: "This email change link is missing its token. Open the link from your email again.", retryable: false };
  try {
    await actions.verify(normalized);
  } catch (error) {
    return describeEmailChangeVerificationError(error);
  }
  try {
    await actions.signOut();
  } catch {
    actions.clearSession();
  }
  actions.toast("Your email address has been changed. Please sign in again.");
  return { kind: "success" };
}
