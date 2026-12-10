export function tourDuration(days: number | null | undefined): string | null {
  return days && Number.isInteger(days) && days > 0 ? `${days} ${days === 1 ? "day" : "days"}` : null;
}

export function departureAvailability(status: string, seats: number) {
  if (status === "CANCELLED") return "cancelled";
  if (status === "FULL" || (status === "OPEN" && seats <= 0)) return "sold out";
  return status === "OPEN" ? "available" : "unavailable";
}

export function galleryIndex(index: number, direction: number, count: number) {
  return count > 0 ? (index + direction + count) % count : 0;
}
