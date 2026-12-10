import Link from "next/link";
import { formatDate, formatPrice } from "@/lib/format";
import { tourFallbackImage } from "@/lib/tour-images";
import type { TourSummary } from "@/lib/types";
import { IconArrowRight } from "./icons";
import { TourImage } from "./tour-image";

export function JourneyEntry({ tour }: { tour: TourSummary }) {
  const noDates = tour.departureCount === 0;
  const soldOut = !noDates && tour.seatsAvailable <= 0;
  const availability = noDates
    ? "New dates soon"
    : soldOut
      ? "Fully booked"
      : tour.seatsAvailable === 1
        ? "1 seat left"
        : `${tour.seatsAvailable} seats left`;
  const tone = noDates ? "soon" : soldOut ? "sold-out" : tour.seatsAvailable <= 3 ? "urgent" : "open";
  const departureNote =
    tour.departureCount > 0
      ? ` · ${tour.departureCount} ${tour.departureCount === 1 ? "date" : "dates"}`
      : "";

  return (
    <article className="journey-entry reveal">
      <Link href={`/tours/${tour.id}`}>
        <div className="journey-entry-media">
          <TourImage
            src={tour.imageUrl}
            alt={tour.name}
            fallbackSrc={tourFallbackImage(tour.name)}
            className="h-full w-full"
          />
        </div>

        <div className="journey-entry-body">
          <div className="journey-entry-meta">
            <p className="journey-entry-caption">Vietnam · Small group</p>
            <p className="journey-entry-availability" data-tone={tone}>
              {availability}
              {departureNote}
            </p>
          </div>

          <h3 className="journey-entry-title">{tour.name}</h3>

          <span className="journey-entry-cue" aria-hidden="true">
            <span>Explore journey</span>
            <IconArrowRight />
          </span>

          <div className="journey-entry-details">
            <div>
              <p className="journey-entry-label">Next departure</p>
              <p className="journey-entry-date">{formatDate(tour.nextDepartureDate)}</p>
            </div>
            <div className="journey-entry-price-block">
              <p className="journey-entry-label">From</p>
              <p className={`journey-entry-price${tour.priceFrom == null ? " journey-entry-price-request" : ""}`}>
                {formatPrice(tour.priceFrom)}
              </p>
            </div>
          </div>
        </div>
      </Link>
    </article>
  );
}
