import { describe, expect, it } from "vitest";
import { departureAvailability, galleryIndex, tourDuration } from "./tour-detail";

describe("tour detail presentation", () => {
  it("uses the supplied duration without guessing from itinerary entries", () => {
    expect(tourDuration(4)).toBe("4 days");
    expect(tourDuration(null)).toBeNull();
  });

  it("distinguishes departure states and only permits open seats", () => {
    expect(departureAvailability("OPEN", 3)).toBe("available");
    expect(departureAvailability("OPEN", 0)).toBe("sold out");
    expect(departureAvailability("FULL", 3)).toBe("sold out");
    expect(departureAvailability("CANCELLED", 3)).toBe("cancelled");
    expect(departureAvailability("CLOSED", 3)).toBe("unavailable");
  });

  it("wraps gallery navigation in both directions", () => {
    expect(galleryIndex(0, -1, 3)).toBe(2);
    expect(galleryIndex(2, 1, 3)).toBe(0);
    expect(galleryIndex(0, 1, 1)).toBe(0);
  });
});
