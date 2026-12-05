import { describe, expect, it } from "vitest";
import { canRateBooking, ratingsPageControls, ratingsPageRequest } from "./tour-ratings";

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

describe("rating eligibility", () => {
  it("allows ratings only for completed bookings", () => {
    expect(canRateBooking("COMPLETED")).toBe(true);
    for (const status of ["PENDING", "PAID", "CONFIRMED", "CANCELLED"]) {
      expect(canRateBooking(status)).toBe(false);
    }
  });
});
