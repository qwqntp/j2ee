export const PUBLIC_RATING_PAGE_SIZE = 5;

/** Only a completed booking proves the traveller actually took the tour. */
export function canRateBooking(status: string): boolean {
  return status === "COMPLETED";
}

/** Zero-based page request for the public ratings list. */
export function ratingsPageRequest(pageNumber: number): { page: number; size: number } {
  return { page: Math.max(0, pageNumber), size: PUBLIC_RATING_PAGE_SIZE };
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
