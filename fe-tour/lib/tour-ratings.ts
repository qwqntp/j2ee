export const PUBLIC_RATING_PAGE_SIZE = 5;

/** Only a completed booking whose trip has ended proves the traveller took the tour. */
export function canRateBooking(status: string, endDate?: string | null): boolean {
  if (status !== "COMPLETED" || !endDate) return false;
  const end = new Date(endDate).getTime();
  return Number.isFinite(end) && end < Date.now();
}

/** Zero-based page request for the public ratings list. */
export function ratingsPageRequest(pageNumber: number): { page: number; size: number } {
  return { page: Math.max(0, pageNumber), size: PUBLIC_RATING_PAGE_SIZE };
}

export type RatingsListState = { pageNumber: number; reloadKey: number };

/** After a successful submit: back to page 0 and refetch, even if already there. */
export function ratingsStateAfterCreate(state: RatingsListState): RatingsListState {
  return { pageNumber: 0, reloadKey: state.reloadKey + 1 };
}

export type RatingsListView = "loading" | "error" | "empty" | "list";

/** Which list branch to render. Empty only follows a successful zero-result load. */
export function ratingsListView(state: {
  loading: boolean;
  loadError: string | null;
  hasPage: boolean;
  ratingCount: number;
}): RatingsListView {
  if (state.hasPage && state.ratingCount > 0) return "list";
  if (state.loadError) return "error";
  if (state.loading || !state.hasPage) return "loading";
  return "empty";
}

/** Control state derived from the current ratings response. */
export function ratingsPageControls(page: {
  page: number;
  hasPrevious: boolean;
  hasNext: boolean;
  totalPages: number;
}): { previousDisabled: boolean; nextDisabled: boolean; label: string } {
  return {
    previousDisabled: page.page === 0 || !page.hasPrevious,
    nextDisabled: !page.hasNext,
    label: `Page ${page.page + 1} of ${Math.max(1, page.totalPages)}`,
  };
}
