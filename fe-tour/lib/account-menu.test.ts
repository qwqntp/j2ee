import { describe, expect, it } from "vitest";
import { accountMenuDestination } from "./account-menu";

describe("account menu destination", () => {
  it("omits the storefront link for administrators and staff already on the storefront", () => {
    for (const role of ["ROLE_ADMIN", "ROLE_STAFF"]) {
      expect(accountMenuDestination(role)).toBeNull();
    }
  });

  it("keeps bookings for regular users", () => {
    expect(accountMenuDestination("ROLE_USER")).toEqual({ href: "/account/bookings", label: "My bookings" });
  });
});
