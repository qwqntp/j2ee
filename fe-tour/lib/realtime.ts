import { createClient, type SupabaseClient } from "@supabase/supabase-js";
import { getTour } from "./api";

export const SEAT_CHANGE_EVENT = "seat-change";

/** Broadcast payload sent when a reservation changes a departure's seat count. */
export type SeatChange = {
  tourId: number;
  departureId: number;
  seatsAvailable: number;
  capacity: number;
};

/** One channel per tour keeps the number of socket connections small. */
export function departureTopic(tourId: number): string {
  return `tour:${tourId}`;
}

function nonNegativeInt(value: unknown): number | null {
  return typeof value === "number" && Number.isSafeInteger(value) && value >= 0 ? value : null;
}

export function parseSeatChange(payload: unknown): SeatChange | null {
  if (!payload || typeof payload !== "object") return null;
  const raw = payload as Record<string, unknown>;
  const tourId = nonNegativeInt(raw.tourId);
  const departureId = nonNegativeInt(raw.departureId);
  const capacity = nonNegativeInt(raw.capacity);
  const seatsAvailable = nonNegativeInt(raw.seatsAvailable);
  if (tourId === null || tourId <= 0 || departureId === null || departureId <= 0 ||
      capacity === null || seatsAvailable === null) {
    return null;
  }
  return {
    tourId,
    departureId,
    capacity,
    seatsAvailable: Math.min(seatsAvailable, capacity),
  };
}

let cached: SupabaseClient | null | undefined;

/**
 * Realtime is optional: with no URL/key the app keeps its normal server-rendered
 * availability and never opens a socket.
 */
export function getSupabaseClient(): SupabaseClient | null {
  if (cached !== undefined) return cached;
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const key = process.env.NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY ||
    process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  if (!url || !key) {
    cached = null;
    return cached;
  }
  cached = createClient(url, key, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  return cached;
}

/**
 * Channels are public because this app authenticates with its own JWT, not with
 * Supabase Auth. Public channels require "Allow public access" in Realtime settings.
 */
export function subscribeToTourSeats(
  tourId: number,
  onChange: (change: SeatChange) => void,
  onStatus?: (connected: boolean) => void,
): () => void {
  const supabase = getSupabaseClient();
  if (!supabase) return () => {};

  const channel = supabase.channel(departureTopic(tourId), { config: { private: false } });
  channel
    .on("broadcast", { event: SEAT_CHANGE_EVENT }, ({ payload }) => {
      const change = parseSeatChange(payload);
      if (!change || change.tourId !== tourId) return;
      onChange(change);
    })
    .subscribe((status) => {
      onStatus?.(status === "SUBSCRIBED");
    });

  return () => {
    onStatus?.(false);
    void supabase.removeChannel(channel);
  };
}

/** Sending without subscribing uses Realtime's HTTP endpoint, so no socket is held open. */
export async function broadcastSeatChange(change: SeatChange): Promise<void> {
  const supabase = getSupabaseClient();
  if (!supabase) return;
  const channel = supabase.channel(departureTopic(change.tourId), {
    config: { private: false },
  });
  try {
    const result = await channel.httpSend(SEAT_CHANGE_EVENT, change);
    if (!result.success) {
      throw new Error(`Supabase Realtime broadcast failed: ${result.status} ${result.error}`);
    }
  } finally {
    await supabase.removeChannel(channel);
  }
}

/**
 * Refresh the tour from the backend first so the broadcast carries the authoritative
 * seat count rather than the count rendered when the viewer opened checkout.
 */
export async function announceSeatReservation(
  tourId: number,
  departureId: number,
  reserved: number,
  fallback: { seatsAvailable: number; capacity: number },
): Promise<void> {
  let seatsAvailable = Math.max(0, fallback.seatsAvailable - reserved);
  let capacity = fallback.capacity;
  try {
    const tour = await getTour(tourId);
    const departure = tour.departures.find((item) => item.id === departureId);
    if (departure) {
      seatsAvailable = departure.seatsAvailable;
      capacity = departure.capacity;
    }
  } catch {
    // A failed refresh still lets other viewers know a reservation happened.
  }
  await broadcastSeatChange({ tourId, departureId, seatsAvailable, capacity });
}
