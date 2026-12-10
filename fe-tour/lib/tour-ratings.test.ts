import { describe, expect, it } from "vitest";
import {
  canRateBooking,
  ratingsListView,
  ratingsPageControls,
  ratingsPageRequest,
  ratingsStateAfterCreate,
} from "./tour-ratings";

describe("public ratings pagination", () => {
  it("requests page 1 with the public page size", () => {
    expect(ratingsPageRequest(1)).toEqual({ page: 1, size: 5 });
  });

  it("disables Previous on page 0 and Next on the last page", () => {
    expect(ratingsPageControls({ page: 0, hasPrevious: false, hasNext: true, totalPages: 3 }))
      .toEqual({ previousDisabled: true, nextDisabled: false, label: "Page 1 of 3" });
    expect(ratingsPageControls({ page: 2, hasPrevious: true, hasNext: false, totalPages: 3 }))
      .toEqual({ previousDisabled: false, nextDisabled: true, label: "Page 3 of 3" });
  });
});

describe("reload after submit", () => {
  it("returns to page 0 and bumps the reload key so the list refetches", () => {
    expect(ratingsStateAfterCreate({ pageNumber: 3, reloadKey: 0 })).toEqual({
      pageNumber: 0,
      reloadKey: 1,
    });
  });

  it("still refetches when already on page 0", () => {
    expect(ratingsStateAfterCreate({ pageNumber: 0, reloadKey: 2 })).toEqual({
      pageNumber: 0,
      reloadKey: 3,
    });
  });
});

describe("list view state", () => {
  it("shows loading before the first response", () => {
    expect(ratingsListView({ loading: true, loadError: null, hasPage: false, ratingCount: 0 }))
      .toBe("loading");
  });

  it("shows error, not empty, when loading fails", () => {
    expect(ratingsListView({ loading: false, loadError: "boom", hasPage: false, ratingCount: 0 }))
      .toBe("error");
  });

  it("shows empty only after a successful zero-result response", () => {
    expect(ratingsListView({ loading: false, loadError: null, hasPage: true, ratingCount: 0 }))
      .toBe("empty");
  });

  it("shows the list when ratings are present", () => {
    expect(ratingsListView({ loading: false, loadError: null, hasPage: true, ratingCount: 2 }))
      .toBe("list");
  });
});

describe("rating eligibility", () => {
  const past = new Date(Date.now() - 86_400_000).toISOString();
  const future = new Date(Date.now() + 86_400_000).toISOString();

  it("allows ratings only for completed bookings whose trip has ended", () => {
    expect(canRateBooking("COMPLETED", past)).toBe(true);
    for (const status of ["PENDING", "PAID", "CONFIRMED", "CANCELLED"]) {
      expect(canRateBooking(status, past)).toBe(false);
    }
  });

  it("rejects a completed booking before the trip ends", () => {
    expect(canRateBooking("COMPLETED", future)).toBe(false);
  });

  it("rejects missing or invalid end dates", () => {
    expect(canRateBooking("COMPLETED", null)).toBe(false);
    expect(canRateBooking("COMPLETED", "")).toBe(false);
    expect(canRateBooking("COMPLETED", "not-a-date")).toBe(false);
    expect(canRateBooking("COMPLETED", undefined)).toBe(false);
  });
});
