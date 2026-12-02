export const REVALIDATION_TIMEOUT_MS = 3_000;

// Called centrally by lib/api.ts after a successful, explicitly scoped admin
// mutation. The access token from localStorage is forwarded so the server route
// can re-check it against the backend and require ROLE_ADMIN before invalidating.
// Revalidation is best-effort: log a warning, never fail the mutation itself,
// and never let a stalled frontend route hang a successful admin action.
export async function revalidateAfterMutation(token: string): Promise<void> {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), REVALIDATION_TIMEOUT_MS);
  try {
    const response = await fetch("/api/revalidate", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({ tourId: null }),
      cache: "no-store",
      signal: controller.signal,
    });
    if (!response.ok) {
      console.warn(`Tour cache revalidation rejected or unavailable (${response.status}).`);
    }
  } catch {
    console.warn("Tour cache revalidation unavailable; cached pages may stay stale until cacheLife expires.");
  } finally {
    clearTimeout(timeout);
  }
}
