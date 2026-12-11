import { cancelBooking, completeBooking, confirmBooking, updateBookingStatus, type TravelerInput } from "./api";
import type { Booking } from "./types";

/** Only admins may create bookings; staff creation is rejected by the API. */
export function canCreateBooking(role: string | null): boolean {
  return role === "ROLE_ADMIN";
}

/** Admin-created bookings always carry an Account ID, never a Customer ID. */
export function buildAdminBookingInput(
  departureId: number,
  guestCount: number,
  accountId: number,
  note?: string,
  travelers?: TravelerInput[],
) {
  return travelers
    ? { departureId, guestCount, accountId, note, travelers }
    : { departureId, guestCount, accountId, note };
}

export function changeOperationalBookingStatus(
  token: string, id: number, status: string, role: string | null,
): Promise<Booking> {
  if (role === "ROLE_ADMIN") return updateBookingStatus(token, id, status);
  if (role === "ROLE_STAFF") {
    if (status === "CONFIRMED") return confirmBooking(token, id);
    if (status === "COMPLETED") return completeBooking(token, id);
    if (status === "CANCELLED") return cancelBooking(token, id);
  }
  throw new Error("This booking action is not permitted for your role.");
}
