import { describe, expect, it } from "vitest";
import { EMPTY_TOUR_FILTERS, tourOutOfRangeRedirectHref } from "./tour-filters";

describe("catalogue out-of-range page redirect", () => {
  it("redirects page 999 of 8 to the last page", () => {
    expect(tourOutOfRangeRedirectHref(EMPTY_TOUR_FILTERS, 999, 8)).toBe("/tours?page=7");
  });

  it("preserves active filters on the last-page href", () => {
    const filters = { ...EMPTY_TOUR_FILTERS, keyword: "hue", destinationId: "2" };
    expect(tourOutOfRangeRedirectHref(filters, 10, 3)).toBe("/tours?keyword=hue&destinationId=2&page=2");
  });

  it("does not redirect in-range pages", () => {
    expect(tourOutOfRangeRedirectHref(EMPTY_TOUR_FILTERS, 0, 8)).toBeNull();
    expect(tourOutOfRangeRedirectHref(EMPTY_TOUR_FILTERS, 7, 8)).toBeNull();
  });

  it("does not redirect when there are no results at all", () => {
    expect(tourOutOfRangeRedirectHref(EMPTY_TOUR_FILTERS, 999, 0)).toBeNull();
  });
});
