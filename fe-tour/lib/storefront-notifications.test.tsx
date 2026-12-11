import { describe, expect, it } from "vitest";
import { ApiError } from "./api";
import { CUSTOMER_NOTIFICATIONS_SIGN_IN_HREF, isNotificationUnauthorizedError } from "../components/notifications/notification-history";

describe("guest customer notifications redirect", () => {
  it("targets sign-in with the notifications page as the return path", () => {
    expect(CUSTOMER_NOTIFICATIONS_SIGN_IN_HREF).toBe("/login?next=%2Faccount%2Fnotifications");
  });

  it("treats only a 401 ApiError as an expired session", () => {
    expect(isNotificationUnauthorizedError(new ApiError(401, "Authentication required"))).toBe(true);
    expect(isNotificationUnauthorizedError(new ApiError(403, "Forbidden"))).toBe(false);
    expect(isNotificationUnauthorizedError(new ApiError(500, "boom"))).toBe(false);
    expect(isNotificationUnauthorizedError(new Error("Authentication required"))).toBe(false);
    expect(isNotificationUnauthorizedError(null)).toBe(false);
  });
});
