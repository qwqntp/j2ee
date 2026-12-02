// Tags used by the cached catalogue/detail reads in lib/tours.ts. Only these
// fixed tags (plus a validated numeric tour id) may be invalidated from a
// client-triggered route handler; callers cannot submit arbitrary tag strings.
export const TOURS_CACHE_TAG = "tours";

export function tourCacheTags(tourId: number | null): string[] {
  return tourId == null ? [TOURS_CACHE_TAG] : [TOURS_CACHE_TAG, `tour-${tourId}`];
}

export function parseTourCacheTags(payload: unknown): string[] | null {
  if (typeof payload !== "object" || payload === null) return null;
  const raw = (payload as { tourId?: unknown }).tourId;
  if (raw == null) return [TOURS_CACHE_TAG];
  if (typeof raw !== "number" || !Number.isSafeInteger(raw) || raw <= 0) return null;
  return tourCacheTags(raw);
}
