import type { AuthSession } from "./types";

export function isConsoleRole(role: string | null | undefined): boolean {
  return role === "ROLE_ADMIN" || role === "ROLE_STAFF";
}

export function hasConsoleAccess(validated: AuthSession | null, stored: AuthSession | null): boolean {
  return !!validated && !!stored && validated.account.id === stored.account.id
    && validated.account.roleName === stored.account.roleName && isConsoleRole(validated.account.roleName);
}

export function consoleHome(role: string | null | undefined): string {
  return role === "ROLE_ADMIN" ? "/admin" : "/admin/bookings";
}

export function canAccessAdminPage(role: string | null | undefined, pathname: string): boolean {
  const path = pathname.replace(/\/+$/, "");
  if (role === "ROLE_ADMIN") return path === "/admin" || path.startsWith("/admin/");
  if (role !== "ROLE_STAFF") return false;
  return /^\/admin\/(bookings|notifications|payments|customers|invoices|departures)$/.test(path)
    || /^\/admin\/(customers|invoices)\/[0-9]+$/.test(path)
    || /^\/admin\/departures\/[0-9]+\/passengers$/.test(path);
}

// Resolve "next" against a dummy origin and inspect the normalized path:
// dot-segment or percent-encoded tricks (e.g. "/%2e%2e%2f%2fevil.com") can
// re-form a leading "//" only after URL normalization or one decode pass,
// which a browser would then treat as a protocol-relative host change.
const DUMMY_ORIGIN = "https://dummy.invalid";

function isSafeRelativePath(next: string): boolean {
  if (!next.startsWith("/")) return false;
  if (/[\\\u0000-\u001f\u007f]/.test(next)) return false;

  let url: URL;
  try {
    url = new URL(next, DUMMY_ORIGIN);
  } catch {
    return false;
  }
  if (url.origin !== DUMMY_ORIGIN) return false;
  if (!url.pathname.startsWith("/") || url.pathname.startsWith("//")) return false;

  let decoded: string;
  try {
    decoded = decodeURIComponent(url.pathname);
  } catch {
    return false;
  }
  if (decoded.includes("\\") || /[\u0000-\u001f\u007f]/.test(decoded)) return false;
  if (decoded.startsWith("//")) return false;

  let decodedUrl: URL;
  try {
    decodedUrl = new URL(decoded, DUMMY_ORIGIN);
  } catch {
    return false;
  }
  return (
    decodedUrl.origin === DUMMY_ORIGIN &&
    decodedUrl.pathname.startsWith("/") &&
    !decodedUrl.pathname.startsWith("//")
  );
}

export function loginDestination(role: string | null | undefined, next: string | null): string {
  if (isConsoleRole(role)) return consoleHome(role);
  return next && isSafeRelativePath(next) ? next : "/tours";
}
