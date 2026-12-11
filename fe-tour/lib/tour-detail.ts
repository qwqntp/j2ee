/**
 * True when a loadTour failure means the tour does not exist. Structural on
 * purpose: loadTour is a `use cache` function, and serialization across the
 * cache boundary can strip the ApiError prototype/status, so an
 * `instanceof ApiError` check alone misses real 404s and strands the visitor
 * on the error boundary instead of the not-found page.
 */
export function isTourNotFoundError(error: unknown): boolean {
  if (typeof error !== "object" || error === null) return false;
  const candidate = error as { status?: unknown; message?: unknown };
  if (candidate.status === 404) return true;
  return typeof candidate.message === "string" && /not found/i.test(candidate.message);
}

export function tourDuration(days: number | null | undefined): string | null {
  return days && Number.isInteger(days) && days > 0 ? `${days} ${days === 1 ? "day" : "days"}` : null;
}

export function departureAvailability(status: string, seats: number) {
  if (status === "CANCELLED") return "cancelled";
  if (status === "FULL" || (status === "OPEN" && seats <= 0)) return "sold out";
  return status === "OPEN" ? "available" : "unavailable";
}

export function galleryIndex(index: number, direction: number, count: number) {
  return count > 0 ? (index + direction + count) % count : 0;
}
