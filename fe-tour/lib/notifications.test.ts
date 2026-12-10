import { describe, expect, it } from "vitest";
import {
  formatRelativeTime,
  formatUnreadCount,
  notificationCategory,
  notificationHref,
  notificationsPath,
  notificationVisual,
  type InAppNotification,
  type NotificationVisual,
} from "./notifications";

const NOW = Date.parse("2026-12-04T12:00:00Z");

function note(overrides: Partial<InAppNotification> = {}): InAppNotification {
  return {
    id: 7,
    type: "BOOKING_CREATED",
    title: "Booking created",
    message: "Your journey is reserved.",
    resourceType: "BOOKING",
    resourceId: 42,
    readAt: null,
    createdAt: "2026-12-04T11:59:00Z",
    ...overrides,
  };
}

describe("unread badge", () => {
  it("hides zero and negative counts", () => {
    expect(formatUnreadCount(0)).toBe("");
    expect(formatUnreadCount(-3)).toBe("");
  });

  it("shows exact counts up to 99 and caps above", () => {
    expect(formatUnreadCount(1)).toBe("1");
    expect(formatUnreadCount(9)).toBe("9");
    expect(formatUnreadCount(99)).toBe("99");
    expect(formatUnreadCount(100)).toBe("99+");
    expect(formatUnreadCount(1_000)).toBe("99+");
  });
});

describe("relative time", () => {
  it("treats anything under 45 seconds as just now", () => {
    expect(formatRelativeTime("2026-12-04T11:59:20Z", NOW)).toBe("Just now");
    expect(formatRelativeTime("2026-12-04T12:00:01Z", NOW)).toBe("Just now");
  });

  it("clamps future timestamps beyond a day to just now", () => {
    expect(formatRelativeTime("2026-12-06T12:00:00Z", NOW)).toBe("Just now");
    expect(formatRelativeTime("2027-01-04T12:00:00Z", NOW)).toBe("Just now");
  });

  it("moves to minutes at 45 seconds and changes at whole minutes", () => {
    expect(formatRelativeTime("2026-12-04T11:59:15Z", NOW)).toBe("1m ago");
    expect(formatRelativeTime("2026-12-04T11:58:01Z", NOW)).toBe("1m ago");
    expect(formatRelativeTime("2026-12-04T11:58:00Z", NOW)).toBe("2m ago");
    expect(formatRelativeTime("2026-12-04T11:01:00Z", NOW)).toBe("59m ago");
  });

  it("moves to hours and days at whole units", () => {
    expect(formatRelativeTime("2026-12-04T11:00:00Z", NOW)).toBe("1h ago");
    expect(formatRelativeTime("2026-12-03T13:00:00Z", NOW)).toBe("23h ago");
    expect(formatRelativeTime("2026-12-03T12:00:00Z", NOW)).toBe("1d ago");
    expect(formatRelativeTime("2026-11-28T12:00:00Z", NOW)).toBe("6d ago");
  });

  it("uses a stable short date from seven days onwards", () => {
    expect(formatRelativeTime("2026-11-27T12:00:00Z", NOW)).toBe("27 Nov 2026");
    expect(formatRelativeTime("2025-04-09T09:30:00+07:00", NOW)).toBe("9 Apr 2025");
  });

  it("returns an empty string for invalid input", () => {
    expect(formatRelativeTime("not-a-date", NOW)).toBe("");
    expect(formatRelativeTime("", NOW)).toBe("");
  });
});

describe("notification destinations", () => {
  it("links a valid customer booking to the owner-only detail route", () => {
    expect(notificationHref(note(), "customer")).toBe("/account/bookings/42");
  });

  it("never invents an admin booking detail route", () => {
    expect(notificationHref(note(), "console")).toBe("/admin/bookings");
  });

  it("links account events to the profile for both variants", () => {
    const accountEvent = note({ resourceType: "ACCOUNT", resourceId: 9 });
    expect(notificationHref(accountEvent, "customer")).toBe("/account/profile");
    expect(notificationHref(accountEvent, "console")).toBe("/account/profile");
  });

  it("rejects missing, invalid and unknown resources", () => {
    expect(notificationHref(note({ resourceType: null, resourceId: 42 }), "customer")).toBeNull();
    expect(notificationHref(note({ resourceType: "BOOKING", resourceId: null }), "console")).toBeNull();
    expect(notificationHref(note({ resourceType: "BOOKING", resourceId: 0 }), "customer")).toBeNull();
    expect(notificationHref(note({ resourceType: "BOOKING", resourceId: -1 }), "customer")).toBeNull();
    expect(notificationHref(note({ resourceType: "BOOKING", resourceId: 1.5 }), "customer")).toBeNull();
    expect(notificationHref(note({ resourceType: "PROMOTION", resourceId: 3 }), "console")).toBeNull();
  });

  it("uses the authorized history route for each variant", () => {
    expect(notificationsPath("customer")).toBe("/account/notifications");
    expect(notificationsPath("console")).toBe("/admin/notifications");
  });
});

describe("event visuals", () => {
  it.each<[string, NotificationVisual]>([
    ["BOOKING_CREATED", { icon: "booking", tone: "neutral" }],
    ["PAYMENT_SUCCEEDED", { icon: "payment", tone: "positive" }],
    ["PAYMENT_FAILED", { icon: "payment-failed", tone: "danger" }],
    ["BOOKING_CONFIRMED", { icon: "confirmed", tone: "positive" }],
    ["BOOKING_CANCELLED", { icon: "cancelled", tone: "danger" }],
    ["BOOKING_EXPIRED", { icon: "expired", tone: "warning" }],
    ["DEPARTURE_RESCHEDULED", { icon: "rescheduled", tone: "warning" }],
    ["PASSWORD_CHANGED", { icon: "security", tone: "neutral" }],
    ["SOMETHING_NEW", { icon: "default", tone: "neutral" }],
    ["", { icon: "default", tone: "neutral" }],
  ])("maps %s", (type, expected) => {
    expect(notificationVisual(type)).toEqual(expected);
  });
});

describe("dispatch categories", () => {
  it.each<[string, string]>([
    ["BOOKING_CREATED", "Booking"],
    ["BOOKING_CONFIRMED", "Booking"],
    ["BOOKING_CANCELLED", "Booking"],
    ["BOOKING_EXPIRED", "Booking"],
    ["PAYMENT_SUCCEEDED", "Payment"],
    ["PAYMENT_FAILED", "Payment"],
    ["PAYMENT_DEADLINE_REMINDER", "Payment"],
    ["DEPARTURE_RESCHEDULED", "Departure"],
    ["DEPARTURE_REMINDER", "Departure"],
    ["PASSWORD_CHANGED", "Account"],
    ["SOMETHING_NEW", "Update"],
  ])("labels %s as %s", (type, expected) => {
    expect(notificationCategory(type)).toBe(expected);
  });
});
