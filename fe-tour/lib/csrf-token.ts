/**
 * The CSRF token is readable by the browser and not a secret. This module has no
 * "use client" directive so the shared API client can call getCsrfToken() from
 * server rendering too, where it simply returns null.
 */
export const CSRF_TOKEN_KEY = "tour_csrf_token";

export function getCsrfToken(): string | null {
  if (typeof window === "undefined") return null;
  return window.localStorage.getItem(CSRF_TOKEN_KEY);
}
