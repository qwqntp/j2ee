import { isConsoleRole } from "./admin-permissions";

export function accountMenuDestination(role: string | null | undefined) {
  return isConsoleRole(role)
    ? null
    : { href: "/account/bookings", label: "My bookings" };
}
