"use client";

import { useEffect, useState } from "react";
import { getTour } from "@/lib/api";
import { seatsLabel } from "@/lib/format";
import { subscribeToTourSeats } from "@/lib/realtime";
import { departureAvailability } from "@/lib/tour-detail";
import type { TourDeparture } from "@/lib/types";
import { ReservationLink } from "./reservation-link";

type Props = {
  tourId: number;
  tourName: string;
  departure: TourDeparture;
  dateLabel: string;
  availableClass: string;
  unavailableClass: string;
  disabledClass: string;
};

export function LiveDepartureSeats({
  tourId,
  tourName,
  departure,
  dateLabel,
  availableClass,
  unavailableClass,
  disabledClass,
}: Props) {
  const [seats, setSeats] = useState(departure.seatsAvailable);
  const [status, setStatus] = useState(departure.status);
  const [live, setLive] = useState(false);

  useEffect(() => {
    let active = true;

    async function reconcile() {
      try {
        const tour = await getTour(tourId);
        const fresh = tour.departures.find((item) => item.id === departure.id);
        if (!active || !fresh) return;
        setSeats(fresh.seatsAvailable);
        setStatus(fresh.status);
      } catch {
        // Live updates are best-effort; keep the last known availability visible.
      }
    }

    const unsubscribe = subscribeToTourSeats(
      tourId,
      (change) => {
        if (change.departureId !== departure.id) return;
        setSeats(change.seatsAvailable);
        void reconcile();
      },
      (connected) => {
        setLive(connected);
        if (connected) void reconcile();
      },
    );

    return () => {
      active = false;
      unsubscribe();
    };
  }, [tourId, departure.id]);

  const state = departureAvailability(status, seats);
  const label = state === "available"
    ? seatsLabel(seats)
    : state === "sold out" ? "Sold out"
    : state === "cancelled" ? "Cancelled"
    : "Unavailable";

  return <>
    <div className={state === "available" ? availableClass : unavailableClass}>
      <span aria-live="polite">{label}</span>
      {live ? <span title="Live availability" className="ml-2 text-[0.7rem] font-normal opacity-70">· live</span> : null}
    </div>
    {state === "available" ? (
      <ReservationLink
        href={`/payment?tourId=${tourId}&departureId=${departure.id}`}
        className="btn-primary"
        ariaLabel={`Reserve ${tourName} on ${dateLabel}`}
        label="Reserve"
      />
    ) : (
      <span className={disabledClass}>Unavailable</span>
    )}
  </>;
}
