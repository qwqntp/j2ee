import { describe, expect, it } from "vitest";
import { buildAdminBookingInput } from "./admin-booking-actions";

describe("admin booking creation", () => {
  it("sends the selected account ID explicitly", () => {
    expect(buildAdminBookingInput(20, 2, 11, "phone booking")).toEqual({
      departureId: 20,
      guestCount: 2,
      accountId: 11,
      note: "phone booking",
    });
  });

  it("passes one traveler row per guest", () => {
    const travelers = [
      { fullName: "Nguyen Van A", phone: "0900000001" },
      { fullName: "Nguyen Van B", phone: "0900000002" },
    ];

    expect(buildAdminBookingInput(20, 2, 11, undefined, travelers)).toEqual({
      departureId: 20,
      guestCount: 2,
      accountId: 11,
      note: undefined,
      travelers,
    });
  });
});
