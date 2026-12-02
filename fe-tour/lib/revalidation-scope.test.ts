import { describe, expect, it } from "vitest";
import { shouldRevalidateAfterMutation } from "./revalidation-scope";

describe("mutation revalidation scope", () => {
  it("includes only tour, departure, image, catalogue and rating-moderation mutations", () => {
    const included: Array<[string, string]> = [
      ["POST", "/api/admin/tours"],
      ["PUT", "/api/admin/tours/7"],
      ["DELETE", "/api/admin/tours/7"],
      ["POST", "/api/tour-departures"],
      ["PUT", "/api/tour-departures/7"],
      ["DELETE", "/api/tour-departures/7"],
      ["POST", "/api/admin/uploads"],
      ["PUT", "/api/admin/ratings/7"],
      ["DELETE", "/api/admin/ratings/7"],
      ["POST", "/api/tourist-destinations"],
      ["PUT", "/api/tourist-destinations/7"],
      ["DELETE", "/api/tourist-destinations/7"],
      ["POST", "/api/accommodations"],
      ["PUT", "/api/accommodations/7"],
      ["DELETE", "/api/accommodations/7"],
      ["POST", "/api/travel-vehicles"],
      ["PUT", "/api/travel-vehicles/7"],
      ["DELETE", "/api/travel-vehicles/7"],
      ["POST", "/api/tour-guides"],
      ["PUT", "/api/tour-guides/7"],
      ["DELETE", "/api/tour-guides/7"],
      ["POST", "/api/tour-images"],
      ["PUT", "/api/tour-images/7"],
      ["DELETE", "/api/tour-images/7"],
    ];
    for (const [method, path] of included) {
      expect(shouldRevalidateAfterMutation(method, path), `${method} ${path}`).toBe(true);
    }
  });

  it("excludes customer booking, payment, profile and auth mutations", () => {
    const excluded: Array<[string, string]> = [
      ["POST", "/api/bookings"],
      ["POST", "/api/bookings/7/cancel"],
      ["POST", "/api/bookings/7/confirm"],
      ["POST", "/api/bookings/7/refund-request"],
      ["PUT", "/api/bookings/7"],
      ["DELETE", "/api/bookings/7"],
      ["POST", "/api/payments"],
      ["PUT", "/api/payments/7"],
      ["POST", "/api/bookings/7/payments/vnpay"],
      ["POST", "/api/payments/vnpay/return"],
      ["PUT", "/api/profile"],
      ["POST", "/api/auth/change-password"],
      ["POST", "/api/auth/verify-email"],
    ];
    for (const [method, path] of excluded) {
      expect(shouldRevalidateAfterMutation(method, path), `${method} ${path}`).toBe(false);
    }
  });

  it("excludes unrelated admin mutations and all reads", () => {
    const excluded: Array<[string, string]> = [
      ["POST", "/api/accounts"],
      ["PUT", "/api/accounts/7"],
      ["DELETE", "/api/accounts/7"],
      ["POST", "/api/admin/bookings"],
      ["PUT", "/api/refunds/7"],
      ["POST", "/api/promotions"],
      ["PUT", "/api/promotions/7"],
      ["DELETE", "/api/promotions/7"],
      ["POST", "/api/invoices"],
      ["PUT", "/api/invoices/7"],
      ["DELETE", "/api/invoices/7"],
      ["GET", "/api/admin/tours"],
      ["GET", "/api/tours/7"],
    ];
    for (const [method, path] of excluded) {
      expect(shouldRevalidateAfterMutation(method, path), `${method} ${path}`).toBe(false);
    }
  });

  it("ignores query strings and non-numeric ids when matching", () => {
    expect(shouldRevalidateAfterMutation("PUT", "/api/admin/tours/7?dry=true")).toBe(true);
    expect(shouldRevalidateAfterMutation("PUT", "/api/admin/tours/latest")).toBe(false);
    expect(shouldRevalidateAfterMutation("post", "/api/admin/tours")).toBe(false);
  });
});
