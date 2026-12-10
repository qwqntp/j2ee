import { describe, expect, it } from "vitest";
import { CUSTOMER_BOOKING_TABS, customerStatusToFilter } from "./booking-list";

describe("customer booking status tabs", () => {
  it("maps All to no filter and each tab to its backend status", () => {
    expect(customerStatusToFilter("All")).toBe("");
    expect(customerStatusToFilter("Pending")).toBe("PENDING");
    expect(customerStatusToFilter("Paid")).toBe("PAID");
    expect(customerStatusToFilter("Confirmed")).toBe("CONFIRMED");
    expect(customerStatusToFilter("Completed")).toBe("COMPLETED");
    expect(customerStatusToFilter("Cancelled")).toBe("CANCELLED");
  });

  it("keeps All first and covers every customer status", () => {
    expect(CUSTOMER_BOOKING_TABS).toEqual([
      "All", "Pending", "Paid", "Confirmed", "Completed", "Cancelled",
    ]);
  });
});
