import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { connection } from "next/server";
import { Suspense } from "react";
import { IconCalendar, IconClock, IconMapPin, IconPhone, IconStar, IconUsers } from "@/components/icons";
import { ReservationLink } from "@/components/reservation-link";
import { TourDetailSkeleton } from "@/components/skeleton";
import { TourGallery } from "@/components/tour-gallery";
import { TourRatings } from "@/components/tour-ratings";
import { ApiError } from "@/lib/api";
import { CHECKOUT_PAYMENT_NOTICE } from "@/lib/checkout-copy";
import { formatDate, formatDateRange, formatDuration, formatPrice, seatsLabel } from "@/lib/format";
import { departureAvailability, tourDuration } from "@/lib/tour-detail";
import { tourFallbackImage } from "@/lib/tour-images";
import { loadTour } from "@/lib/tours";
import type { TourDetail } from "@/lib/types";
import "./tour-detail.module.css";

const styles = new Proxy({} as Record<string, string>, { get: (_, key) => String(key) });

export const metadata: Metadata = {
  title: "Journey details",
  description: "A small-group journey through Vietnam, with dates, prices and local guides.",
};

type Props = { params: Promise<{ id: string }> };

export default function TourDetailPage({ params }: Props) {
  return <Suspense fallback={<TourDetailSkeleton />}><TourDetailContent params={params} /></Suspense>;
}

async function TourDetailContent({ params }: Props) {
  const id = Number((await params).id);
  if (!Number.isInteger(id) || id <= 0) notFound();
  await connection();
  let tour: TourDetail;
  try {
    tour = await loadTour(id);
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) notFound();
    throw error;
  }

  const next = tour.departures[0] ?? null;
  const available = tour.departures.filter((d) => departureAvailability(d.status, d.seatsAvailable) === "available");
  const price = available.length ? Math.min(...available.map((d) => d.price)) : null;
  const duration = tourDuration(tour.durationDays);
  const fallback = tourFallbackImage(tour.name, ...tour.destinationNames);
  // Public API descriptions may be the first itinerary entry, not a separate overview.
  const description = tour.description && !tour.itinerary.some((item) => item.trim() === tour.description?.trim()) ? tour.description : null;

  return (
    <div className={`tour-detail-scope ${styles.detail}`}>
      <section className="shell pt-8 sm:pt-10">
        <nav aria-label="Breadcrumb" className={styles.breadcrumb}>
          <Link href="/">Home</Link><span aria-hidden="true">/</span>
          <Link href="/tours">Journeys</Link><span aria-hidden="true">/</span>
          <span aria-current="page">{tour.name}</span>
        </nav>
        <div className={`${styles.intro} page-intro`}>
          <h1>{tour.name}</h1>
          {description && <p>{description}</p>}
          <div className={styles.meta}>
            {duration && <span><IconClock />{duration}</span>}
            {tour.destinationNames.map((destination) => <span key={destination}><IconMapPin />{destination}</span>)}
          </div>
        </div>
        <TourGallery images={tour.imageUrls} fallback={fallback} name={tour.name} />
      </section>

      <div className={`shell ${styles.body}`}>
        <div className={styles.story}>
          {tour.itinerary.length > 0 && <section className={styles.section}>
            <h2>Your itinerary</h2>
            <ol className={styles.timeline}>
              {tour.itinerary.map((item, index) => <li key={`${index}-${item}`} className="reveal">
                <span className={styles.day}>{String(index + 1).padStart(2, "0")}</span>
                <div><h3>Day {index + 1}</h3><p>{item}</p></div>
              </li>)}
            </ol>
          </section>}
          <section className={`${styles.section} reveal`}>
            <h2>Journey details</h2>
            <dl className={styles.details}>
              {tour.accommodationName && <div><dt><IconStar /> Accommodation</dt><dd>{tour.accommodationName}{tour.accommodationType ? ` · ${tour.accommodationType}` : ""}{tour.accommodationRating != null ? ` · ${tour.accommodationRating} / 5` : ""}</dd></div>}
              {tour.guideName && <div><dt><IconUsers /> Guide</dt><dd>{tour.guideName}{tour.guidePhone && <a href={`tel:${tour.guidePhone.replace(/\s/g, "")}`}><IconPhone /> {tour.guidePhone}</a>}</dd></div>}
              {tour.destinationNames.length > 0 && <div><dt><IconMapPin /> Destinations</dt><dd>{tour.destinationNames.join(", ")}</dd></div>}
              {tour.vehicleTypes.length > 0 && <div><dt><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="4" y="4" width="16" height="14" rx="3" /><path d="M4 12h16M7 18v2m10-2v2M8 15h.01M16 15h.01" /></svg> Transport</dt><dd>{tour.vehicleTypes.join(", ")}</dd></div>}
              {!tour.accommodationName && !tour.guideName && !tour.destinationNames.length && !tour.vehicleTypes.length && <div><dd>Details will be confirmed when available.</dd></div>}
            </dl>
          </section>
          <section className={`${styles.reviews} reveal`}><TourRatings tourId={tour.id} detailPage /></section>
        </div>
        <aside className={styles.aside} aria-label="Booking summary">
          <div className={styles.booking}>
            <h2>Plan your journey</h2>
            {price !== null ? <p className={styles.price}><small>From</small> {formatPrice(price)} <small>per traveller</small></p> : <p className={styles.notice}>No available departures at present.</p>}
            <dl className={styles.summary}>
              {duration && <div><dt><IconClock /> Duration</dt><dd>{duration}</dd></div>}
              {next && <div><dt><IconCalendar /> Next departure</dt><dd>{formatDate(next.startDate)}</dd></div>}
              {next && <div><dt><IconUsers /> Group size</dt><dd>Up to {next.capacity}</dd></div>}
              {next?.meetingPoint && <div><dt><IconMapPin /> Meeting point</dt><dd>{next.meetingPoint}</dd></div>}
            </dl>
            <Link href="#departures" className="btn-primary w-full">See departure dates</Link>
            <p className={styles.paymentNotice}>{CHECKOUT_PAYMENT_NOTICE}</p>
          </div>
        </aside>
      </div>

      <section id="departures" className={styles.departures}>
        <div className="shell">
          <h2>Choose your departure</h2>
          <p className={styles.departureIntro}>Prices are per traveller. Availability is shown for each date.</p>
          {tour.departures.length === 0 ? <div className={styles.empty}><h3>No dates open just yet</h3><p>There are no scheduled departures available for this journey.</p></div> :
            <ul className={styles.departureList}>{tour.departures.map((departure) => {
              const state = departureAvailability(departure.status, departure.seatsAvailable);
              return <li key={departure.id} className={`${styles.departure} reveal`}>
                <div><h3>{formatDateRange(departure.startDate, departure.endDate)}</h3><p>{formatDuration(departure.startDate, departure.endDate)}{departure.meetingPoint ? ` · ${departure.meetingPoint}` : ""}</p></div>
                <div><span className={styles.departurePrice}>{formatPrice(departure.price)}</span><p>per traveller</p></div>
                <div className={state === "available" ? styles.available : styles.unavailable}>{state === "available" ? seatsLabel(departure.seatsAvailable) : state === "sold out" ? "Sold out" : state === "cancelled" ? "Cancelled" : "Unavailable"}</div>
                {state === "available" ? <ReservationLink href={`/payment?tourId=${tour.id}&departureId=${departure.id}`} className="btn-primary" ariaLabel={`Reserve ${tour.name} on ${formatDateRange(departure.startDate, departure.endDate)}`} label="Reserve" /> : <span className={styles.disabled}>Unavailable</span>}
              </li>;
            })}</ul>}
        </div>
      </section>
    </div>
  );
}
