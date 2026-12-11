import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { connection } from "next/server";
import { Suspense } from "react";
import { IconArrowRight, IconClock, IconMapPin, IconPhone, IconStar, IconUsers } from "@/components/icons";
import { TourDetailSkeleton } from "@/components/skeleton";
import { LiveDepartureSeats } from "@/components/live-departure-seats";
import { ItineraryTimeline } from "@/components/itinerary-timeline";
import { TourGallery } from "@/components/tour-gallery";
import { TourImage } from "@/components/tour-image";
import { TourRatings } from "@/components/tour-ratings";
import { CHECKOUT_PAYMENT_NOTICE } from "@/lib/checkout-copy";
import { formatDate, formatDateRange, formatDuration, formatPrice } from "@/lib/format";
import { departureAvailability, tourDuration } from "@/lib/tour-detail";
import { tourFallbackImage } from "@/lib/tour-images";
import { loadTour } from "@/lib/tours";
import PublicNotFound from "../../not-found";
import "./tour-detail.module.css";

const styles = new Proxy({} as Record<string, string>, { get: (_, key) => String(key) });

export const metadata: Metadata = {
  title: "Journey details",
  description: "A small-group journey through Vietnam, with dates, prices and local guides.",
};

type Props = { params: Promise<{ id: string }> };

// Drop a leading "Ngày N:" label only when it matches the item position;
// the numbered waypoint already carries the day number.
function stripDayPrefix(item: string, index: number): string {
  const match = item.match(/^Ngày\s*(\d+)\s*:\s*/i);
  return match && Number(match[1]) === index + 1 ? item.slice(match[0].length) : item;
}

export default function TourDetailPage({ params }: Props) {
  return <Suspense fallback={<TourDetailSkeleton />}><TourDetailContent params={params} /></Suspense>;
}

async function TourDetailContent({ params }: Props) {
  const id = Number((await params).id);
  if (!Number.isInteger(id) || id <= 0) notFound();
  await connection();
  // Missing tours render the not-found UI inline: notFound() thrown after
  // streaming has started cannot swap the boundary and becomes an RSC error.
  const tour = await loadTour(id);
  if (!tour) return <PublicNotFound />;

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
        <TourGallery images={tour.imageUrls} fallback={fallback} name={tour.name} caption={tour.destinationNames.length ? tour.destinationNames.join(" · ") : undefined} />
      </section>

      <div className={`shell ${styles.body}`}>
        <div className={styles.story}>
          {tour.itinerary.length > 0 && <section className={styles.section}>
            <h2>Your itinerary</h2>
            <ItineraryTimeline className={styles.timeline}>
              {tour.itinerary.map((item, index) => <li key={`${index}-${item}`}>
                <div className={styles.rail} aria-hidden="true">
                  <svg className={styles.waypoint} viewBox="0 0 44 44"><circle className={styles.waypointCircle} cx="22" cy="22" r="21" transform="rotate(-90 22 22)" /></svg>
                  <span className={styles.dayNumber}>{String(index + 1).padStart(2, "0")}</span>
                  {index < tour.itinerary.length - 1 && <svg className={styles.connectorSvg} viewBox="0 0 44 100" preserveAspectRatio="none"><path className={styles.connectorPath} d="M22 0 V100" vectorEffect="non-scaling-stroke" /></svg>}
                </div>
                <div className={styles.timelineBody}><h3>Day {String(index + 1).padStart(2, "0")}</h3><p>{stripDayPrefix(item, index)}</p></div>
              </li>)}
            </ItineraryTimeline>
          </section>}
          <section className={`${styles.section} reveal`}>
            <h2>Journey details</h2>
            <dl className={styles.details}>
              {tour.accommodationName && <div><dt><IconStar /> Accommodation</dt><dd><strong className={styles.detailLead}>{tour.accommodationName}</strong>{(tour.accommodationType || tour.accommodationRating != null) && <span className={styles.detailMeta}> · {[tour.accommodationType, tour.accommodationRating != null ? `${tour.accommodationRating} / 5` : null].filter(Boolean).join(" · ")}</span>}</dd></div>}
              {tour.guideName && <div><dt><IconUsers /> Guide</dt><dd><strong className={styles.detailLead}>{tour.guideName}</strong>{tour.guidePhone && <a href={`tel:${tour.guidePhone.replace(/\s/g, "")}`}><IconPhone /> {tour.guidePhone}</a>}</dd></div>}
              {tour.destinationNames.length > 0 && <div><dt><IconMapPin /> Destinations</dt><dd>{tour.destinationNames.join(" · ")}</dd></div>}
              {tour.vehicleTypes.length > 0 && <div><dt><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="4" y="4" width="16" height="14" rx="3" /><path d="M4 12h16M7 18v2m10-2v2M8 15h.01M16 15h.01" /></svg> Transport</dt><dd>{tour.vehicleTypes.join(" · ")}</dd></div>}
              {!tour.accommodationName && !tour.guideName && !tour.destinationNames.length && !tour.vehicleTypes.length && <div><dd>Details will be confirmed when available.</dd></div>}
            </dl>
          </section>
          <section className={`${styles.reviews} reveal`}><TourRatings key={tour.id} tourId={tour.id} detailPage /></section>
        </div>
        <aside className={styles.aside} aria-label="Booking summary">
          <div className={styles.booking}>
            <div className={styles.poster}>
              <TourImage src={tour.imageUrls[0] ?? null} fallbackSrc={fallback} alt="" className={styles.posterImage} />
              <p className={styles.annotation}><span aria-hidden="true" className={styles.annotationRule} />Destination · {tour.destinationNames[0] ?? "Vietnam"}</p>
            </div>
            <div className={styles.bookingBody}>
              <p className={styles.kicker}><span aria-hidden="true" className={styles.kickerRule} />Plan your journey</p>
              <h2>Your next journey.</h2>
              {price !== null ? <p className={styles.price}><small>From · Per traveller</small><span>{formatPrice(price)}</span></p> : <p className={styles.notice}>No available departures at present.</p>}
              <dl className={styles.summary}>
                {duration && <div><dt>Duration</dt><dd>{duration}</dd></div>}
                {next && <div><dt>Next departure</dt><dd>{formatDate(next.startDate)}</dd></div>}
                {next && <div><dt>Group size</dt><dd>Up to {next.capacity}</dd></div>}
                {next?.meetingPoint && <div className={styles.summaryWide}><dt>Meeting point</dt><dd>{next.meetingPoint}</dd></div>}
              </dl>
              <div className={styles.perforation} aria-hidden="true" />
              <Link href="#departures" className="btn-primary w-full">See departure dates <IconArrowRight className="h-4 w-4" /></Link>
              <p className={styles.paymentNotice}>{CHECKOUT_PAYMENT_NOTICE}</p>
            </div>
          </div>
        </aside>
      </div>

      <section id="departures" className={styles.departures}>
        <div className="shell">
          <h2>Choose your departure</h2>
          <p className={styles.departureIntro}>Prices are per traveller. Availability is shown for each date.</p>
          {tour.departures.length === 0 ? <div className={styles.empty}><h3>No dates open just yet</h3><p>There are no scheduled departures available for this journey.</p></div> :
            <ul className={styles.departureList}>{tour.departures.map((departure) => {
              return <li key={departure.id} className={`${styles.departure} reveal`}>
                <div><h3>{formatDateRange(departure.startDate, departure.endDate)}</h3><p>{formatDuration(departure.startDate, departure.endDate)}{departure.meetingPoint ? ` · ${departure.meetingPoint}` : ""}</p></div>
                <div><span className={styles.departurePrice}>{formatPrice(departure.price)}</span><p>per traveller</p></div>
                <LiveDepartureSeats
                  key={`${departure.id}-${departure.seatsAvailable}-${departure.status}`}
                  tourId={tour.id}
                  tourName={tour.name}
                  departure={departure}
                  dateLabel={formatDateRange(departure.startDate, departure.endDate)}
                  availableClass={styles.available}
                  unavailableClass={styles.unavailable}
                  disabledClass={styles.disabled}
                />
              </li>;
            })}</ul>}
        </div>
      </section>
    </div>
  );
}
