import { apiRequest } from "./api";
import type { PageData } from "./types";

export type InAppNotification = {
  id: number;
  type: string;
  title: string;
  message: string;
  resourceType: string | null;
  resourceId: number | null;
  readAt: string | null;
  createdAt: string;
};

export type NotificationVariant = "customer" | "console";
export type NotificationIconName =
  | "booking"
  | "payment"
  | "payment-failed"
  | "confirmed"
  | "cancelled"
  | "expired"
  | "rescheduled"
  | "security"
  | "default";
export type NotificationTone = "positive" | "warning" | "danger" | "neutral";
export type NotificationVisual = { icon: NotificationIconName; tone: NotificationTone };

const MONTHS = [
  "Jan", "Feb", "Mar", "Apr", "May", "Jun",
  "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
];

const SECOND = 1_000;
const MINUTE = 60 * SECOND;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

/** Unread badge label: empty means no badge, above 99 is capped. */
export function formatUnreadCount(count: number): string {
  if (!Number.isFinite(count) || count <= 0) return "";
  if (count > 99) return "99+";
  return String(Math.floor(count));
}

/** Short relative label for a notification timestamp; empty for invalid input. */
export function formatRelativeTime(iso: string, now = Date.now()): string {
  const timestamp = Date.parse(iso);
  if (!Number.isFinite(timestamp) || !Number.isFinite(now)) return "";
  const elapsed = now - timestamp;
  // Future timestamps (clock skew) and the first 45 seconds both read as now.
  if (elapsed <= 0 || elapsed < 45 * SECOND) return "Just now";
  if (elapsed < HOUR) return `${Math.max(1, Math.floor(elapsed / MINUTE))}m ago`;
  if (elapsed < DAY) return `${Math.floor(elapsed / HOUR)}h ago`;
  if (elapsed < 7 * DAY) return `${Math.floor(elapsed / DAY)}d ago`;
  const date = new Date(timestamp);
  // UTC parts keep the label stable across browser time zones.
  return `${date.getUTCDate()} ${MONTHS[date.getUTCMonth()]} ${date.getUTCFullYear()}`;
}

/**
 * Authorization-safe destination. Only a positive integer booking id can form a
 * customer detail link; console users always land on the authorized list route.
 */
export function notificationHref(
  notification: InAppNotification,
  variant: NotificationVariant,
): string | null {
  const { resourceType, resourceId } = notification;
  if (resourceType === "BOOKING" && typeof resourceId === "number"
    && Number.isInteger(resourceId) && resourceId > 0) {
    return variant === "customer" ? `/account/bookings/${resourceId}` : "/admin/bookings";
  }
  if (resourceType === "ACCOUNT") return "/account/profile";
  return null;
}

export function notificationsPath(variant: NotificationVariant): "/account/notifications" | "/admin/notifications" {
  return variant === "customer" ? "/account/notifications" : "/admin/notifications";
}

export function notificationVisual(type: string): NotificationVisual {
  switch (type) {
    case "BOOKING_CREATED": return { icon: "booking", tone: "neutral" };
    case "PAYMENT_SUCCEEDED": return { icon: "payment", tone: "positive" };
    case "PAYMENT_FAILED": return { icon: "payment-failed", tone: "danger" };
    case "BOOKING_CONFIRMED": return { icon: "confirmed", tone: "positive" };
    case "BOOKING_CANCELLED": return { icon: "cancelled", tone: "danger" };
    case "BOOKING_EXPIRED": return { icon: "expired", tone: "warning" };
    case "DEPARTURE_RESCHEDULED": return { icon: "rescheduled", tone: "warning" };
    case "DEPARTURE_REMINDER": return { icon: "rescheduled", tone: "neutral" };
    case "PAYMENT_DEADLINE_REMINDER": return { icon: "expired", tone: "warning" };
    case "PASSWORD_CHANGED": return { icon: "security", tone: "neutral" };
    default: return { icon: "default", tone: "neutral" };
  }
}

/** Short editorial label shown above each dispatch title. */
export function notificationCategory(type: string): string {
  switch (type) {
    case "BOOKING_CREATED":
    case "BOOKING_CONFIRMED":
    case "BOOKING_CANCELLED":
    case "BOOKING_EXPIRED": return "Booking";
    case "PAYMENT_SUCCEEDED":
    case "PAYMENT_FAILED":
    case "PAYMENT_DEADLINE_REMINDER": return "Payment";
    case "DEPARTURE_RESCHEDULED":
    case "DEPARTURE_REMINDER": return "Departure";
    case "PASSWORD_CHANGED": return "Account";
    default: return "Update";
  }
}

/** Cookie-authenticated reads; the access token is intentionally not passed. */
export function listNotifications(
  page = 0,
  size = 20,
  signal?: AbortSignal,
): Promise<PageData<InAppNotification>> {
  return apiRequest<PageData<InAppNotification>>(
    `/api/notifications?page=${page}&size=${size}`,
    { signal, cache: "no-store" },
  );
}

export function getUnreadCount(signal?: AbortSignal): Promise<number> {
  return apiRequest<number>("/api/notifications/unread-count", { signal, cache: "no-store" });
}

export function markNotificationRead(id: number, signal?: AbortSignal): Promise<void> {
  return apiRequest<void>(`/api/notifications/${id}/read`, {
    method: "PATCH",
    allowEmpty: true,
    signal,
  });
}

export function markAllNotificationsRead(signal?: AbortSignal): Promise<void> {
  return apiRequest<void>("/api/notifications/read-all", {
    method: "PATCH",
    allowEmpty: true,
    signal,
  });
}
