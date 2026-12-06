import Link from "next/link";
import { motion, useReducedMotion } from "motion/react";
import { MOTION_DURATION, MOTION_EASE } from "@/lib/motion/config";
import { statusLabel } from "@/lib/bookings";
import { formatDateRange, formatPrice } from "@/lib/format";
import { tourFallbackImage } from "@/lib/tour-images";
import type { Booking } from "@/lib/types";
import { IconArrowRight } from "./icons";
import { TourImage } from "./tour-image";

const STATUS_TEXT: Record<string, string> = {
  PENDING: "text-terracotta",
  PAID: "text-forest",
  CONFIRMED: "text-forest",
  COMPLETED: "text-muted",
  CANCELLED: "text-terracotta/80",
};

/** Editorial ink notes keyed to the booking's actual status — no invented data. */
const STATUS_ANNOTATION: Record<string, string> = {
  PAID: "A journey ahead",
  CONFIRMED: "Next departure",
  COMPLETED: "Memory collected",
};

function PaidStamp({ reduce, delay }: { reduce: boolean | null; delay: number }) {
  return (
    <motion.span
      aria-hidden="true"
      initial={reduce ? false : { opacity: 0, scale: 1.3, rotate: -20 }}
      animate={{ opacity: 0.92, scale: 1, rotate: -10 }}
      transition={{ duration: 0.22, delay: reduce ? 0 : delay, ease: MOTION_EASE }}
      className="pointer-events-none relative grid size-[68px] shrink-0 place-items-center rounded-full text-[#A34F3D] drop-shadow-[0_0_10px_rgba(247,244,236,0.85)] sm:size-[76px]"
    >
      <span className="absolute inset-0 rounded-full border-[2.5px] border-current opacity-70" />
      <span className="absolute inset-[7px] rounded-full border border-current opacity-60" />
      <span className="absolute left-[18%] top-1/2 size-1 -translate-y-1/2 rounded-full bg-current opacity-70" />
      <span className="absolute right-[18%] top-1/2 size-1 -translate-y-1/2 rounded-full bg-current opacity-70" />
      <span className="relative flex flex-col items-center text-center">
        <span className="font-display text-[17px] font-bold leading-none tracking-[0.08em] sm:text-[19px]">
          PAID
        </span>
        <span className="mt-1 text-[6.5px] font-semibold uppercase tracking-[0.18em] sm:text-[7px]">
          Payment received
        </span>
      </span>
    </motion.span>
  );
}

export function TripCard({
  booking,
  basePath = "/my-trips",
  entryNumber,
}: {
  booking: Booking;
  basePath?: string;
  entryNumber?: number;
}) {
  const reduce = useReducedMotion();
  const tour = booking.tour;
  const tourName = tour?.tourName ?? `Booking ${booking.bookingCode}`;
  const fallback = tourFallbackImage(tourName);
  const detailHref = `${basePath}/${booking.id}`;
  const isPaid = booking.status === "PAID";
  const statusText = STATUS_TEXT[booking.status] ?? "text-muted";
  const annotation = STATUS_ANNOTATION[booking.status];
  const revealDelay = entryNumber ? Math.min((entryNumber - 1) * 0.05, 0.3) : 0;

  return (
    <motion.article
      initial={reduce ? false : { opacity: 0, y: 18 }}
      whileInView={{ opacity: 1, y: 0 }}
      viewport={{ once: true, margin: "-40px" }}
      transition={{ duration: MOTION_DURATION.editorial, ease: MOTION_EASE, delay: revealDelay }}
      className="group relative py-8 sm:py-10"
    >
      <div className="flex flex-wrap items-baseline gap-x-4 gap-y-1">
        {entryNumber ? (
          <p className="eyebrow text-terracotta">
            Entry No. {String(entryNumber).padStart(3, "0")}
          </p>
        ) : null}
        <p className="text-[11px] font-semibold uppercase tracking-[0.16em] text-muted">
          {booking.bookingCode}
        </p>
        {!isPaid ? (
          <p className={`text-[11px] font-semibold uppercase tracking-[0.16em] ${statusText}`}>
            {statusLabel(booking.status)}
          </p>
        ) : null}
      </div>

      <div className="relative mt-6 grid gap-6 sm:grid-cols-[19rem_1fr] lg:grid-cols-[22rem_1fr] lg:gap-10">
        <div className="relative">
          <Link
            href={detailHref}
            aria-label={`View ${tourName}`}
            className="group/link relative block aspect-[16/10] overflow-hidden bg-sage/20"
          >
            <TourImage
              src={tour?.imageUrl ?? null}
              alt={tourName}
              fallbackSrc={fallback}
              className="absolute inset-0 h-full w-full transition-transform duration-700 group-hover/link:scale-[1.03]"
            />
          </Link>
          <p className="mt-2 truncate text-[11px] font-semibold uppercase tracking-[0.16em] text-muted">
            {tourName}
          </p>
        </div>

        <div className="flex min-w-0 flex-col">
          <div className="flex items-start gap-4">
            <div className="min-w-0 flex-1">
              <h3 className="font-display text-[26px] leading-tight tracking-tight text-forest-deep sm:text-3xl">
                <Link
                  href={detailHref}
                  className="underline decoration-transparent decoration-1 underline-offset-4 transition hover:decoration-forest/50"
                >
                  {tourName}
                </Link>
              </h3>
              {annotation ? (
                <p className={`mt-2 text-[11px] font-semibold uppercase tracking-[0.18em] ${statusText}`}>
                  {annotation}
                </p>
              ) : null}
            </div>
            {isPaid ? <PaidStamp reduce={reduce} delay={revealDelay + 0.35} /> : null}
          </div>

          <dl className="mt-6 grid gap-x-8 gap-y-4 sm:grid-cols-2">
            <div>
              <dt className="text-xs text-muted">
                Journey dates
              </dt>
              <dd className="mt-1 text-sm text-charcoal">
                {formatDateRange(tour?.startDate, tour?.endDate)}
              </dd>
            </div>
            {tour?.meetingPoint ? (
              <div>
                <dt className="text-xs text-muted">
                  Departure point
                </dt>
                <dd className="mt-1 truncate text-sm text-charcoal">{tour.meetingPoint}</dd>
              </div>
            ) : null}
            <div>
              <dt className="text-xs text-muted">
                Travellers
              </dt>
              <dd className="mt-1 text-sm text-charcoal">
                {booking.guestCount} {booking.guestCount === 1 ? "traveller" : "travellers"} ·{" "}
                {booking.guestCount} {booking.guestCount === 1 ? "seat" : "seats"}
              </dd>
            </div>
          </dl>

          <div className="mt-auto flex flex-wrap items-end justify-between gap-4 pt-6 sm:mt-8">
            <p>
              <span className="block text-[10px] font-semibold uppercase tracking-[0.16em] text-muted">
                Total
              </span>
              <span className="mt-1 block font-display text-2xl leading-none text-forest-deep">
                {formatPrice(booking.totalAmount)}
              </span>
            </p>
            <Link
              href={detailHref}
              className="group/action inline-flex min-h-11 items-center gap-2 text-sm font-semibold text-forest underline decoration-forest/30 underline-offset-4 transition-colors hover:text-forest-deep hover:decoration-forest"
            >
              {booking.status === "PENDING" ? "Complete payment" : "View trip"}
              <IconArrowRight className="h-4 w-4 transition-transform group-hover/action:translate-x-0.5 motion-reduce:transform-none" />
            </Link>
          </div>
        </div>
      </div>
    </motion.article>
  );
}