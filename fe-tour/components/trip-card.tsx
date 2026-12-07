import Link from "next/link";
import { motion, useReducedMotion } from "motion/react";
import { MOTION_DURATION, MOTION_EASE } from "@/lib/motion/config";
import { bookingStatusMark } from "@/lib/bookings";
import { formatDateRange, formatPrice } from "@/lib/format";
import { tourFallbackImage } from "@/lib/tour-images";
import type { Booking } from "@/lib/types";
import { IconArrowRight } from "./icons";
import { TourImage } from "./tour-image";

const TEXT_TONE = {
  pending: "text-terracotta",
  confirmed: "text-forest",
  cancelled: "text-[#A34F3D]/80",
  neutral: "text-muted",
} as const;

/** Editorial ink notes keyed to the booking's actual status — no invented data. */
const STATUS_ANNOTATION: Record<string, string> = {
  PAID: "A journey ahead",
  CONFIRMED: "Next departure",
  COMPLETED: "Memory collected",
};

const ANNOTATION_TONE: Record<string, string> = {
  PAID: "text-forest",
  CONFIRMED: "text-forest",
  COMPLETED: "text-forest/80",
};

const STAMP_CONFIG = {
  PAID: {
    ink: "#A34F3D",
    rotate: -10,
    from: -20,
    primary: "PAID",
    secondary: "Payment received",
    primaryClass: "text-[17px] tracking-[0.08em] sm:text-[19px]",
    label: "Paid, payment received",
  },
  COMPLETED: {
    ink: "#45634A",
    rotate: 8,
    from: 20,
    primary: "COMPLETED",
    secondary: "Journey complete",
    primaryClass: "scale-x-[0.8] text-[10px] tracking-[0.02em] whitespace-nowrap sm:text-[11px]",
    label: "Completed, journey complete",
  },
} as const;

type StampStatus = keyof typeof STAMP_CONFIG;

function StampStar({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 10 10" aria-hidden="true" className={className} fill="currentColor">
      <path d="M5 0 6.2 3.8 10 5 6.2 6.2 5 10 3.8 6.2 0 5 3.8 3.8Z" />
    </svg>
  );
}

function TravelStamp({
  status,
  reduce,
  delay,
}: {
  status: StampStatus;
  reduce: boolean | null;
  delay: number;
}) {
  const config = STAMP_CONFIG[status];

  return (
    <motion.span
      role="img"
      aria-label={config.label}
      initial={reduce ? false : { opacity: 0, scale: 1.3, rotate: config.from }}
      animate={{ opacity: 0.92, scale: 1, rotate: config.rotate }}
      transition={{ duration: 0.22, delay: reduce ? 0 : delay, ease: MOTION_EASE }}
      style={{ color: config.ink }}
      className="pointer-events-none relative grid size-[68px] shrink-0 place-items-center rounded-full drop-shadow-[0_0_10px_rgba(247,244,236,0.85)] sm:size-[76px]"
    >
      <span className="absolute inset-0 rounded-full border-[2.5px] border-current opacity-70" />
      <span className="absolute inset-[7px] rounded-full border border-current opacity-60" />
      <StampStar className="absolute left-1/2 top-[14%] size-1.5 -translate-x-1/2 opacity-70" />
      <StampStar className="absolute bottom-[14%] left-1/2 size-1.5 -translate-x-1/2 opacity-70" />
      <span className="relative flex flex-col items-center text-center">
        <span className={`font-display font-bold uppercase leading-none ${config.primaryClass}`}>
          {config.primary}
        </span>
        <span className="mt-1 text-[6.5px] font-semibold uppercase tracking-[0.18em] sm:text-[7px]">
          {config.secondary}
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
  const mark = bookingStatusMark(booking.status);
  const annotation = STATUS_ANNOTATION[booking.status];
  const annotationTone = ANNOTATION_TONE[booking.status] ?? "text-muted";
  const revealDelay = entryNumber ? Math.min((entryNumber - 1) * 0.05, 0.3) : 0;
  // Prints sit like pasted keepsakes — a hair off-square, straightened on hover.
  const printTilt = entryNumber && entryNumber % 2 === 0 ? "rotate-[1deg]" : "-rotate-[1deg]";

  return (
    <motion.article
      initial={reduce ? false : { opacity: 0, y: 18 }}
      whileInView={{ opacity: 1, y: 0 }}
      viewport={{ once: true, margin: "-40px" }}
      transition={{ duration: MOTION_DURATION.editorial, ease: MOTION_EASE, delay: revealDelay }}
      className="group relative py-8 sm:py-10"
    >
      <div className="flex flex-wrap items-baseline gap-x-5 gap-y-1">
        {entryNumber ? (
          <p className="font-display text-base italic text-terracotta">
            Entry no. {String(entryNumber).padStart(3, "0")}
          </p>
        ) : null}
        <p className="text-[10px] font-semibold uppercase tracking-[0.18em] text-muted">
          {booking.bookingCode}
        </p>
      </div>

      <div className="relative mt-6 grid gap-6 sm:grid-cols-[19rem_1fr] lg:grid-cols-[22rem_1fr] lg:gap-10">
        <Link
          href={detailHref}
          aria-label={`View ${tourName}`}
          className={`group/link block self-start bg-white p-2 shadow-[0_18px_36px_-30px_rgba(38,51,45,0.65)] transition-[rotate,box-shadow] duration-500 ease-out hover:rotate-0 hover:shadow-[0_24px_44px_-28px_rgba(38,51,45,0.55)] ${printTilt}`}
        >
          <span className="relative block aspect-[16/10] overflow-hidden bg-sage/20">
            <TourImage
              src={tour?.imageUrl ?? null}
              alt={tourName}
              fallbackSrc={fallback}
              className="absolute inset-0 h-full w-full transition-transform duration-700 group-hover/link:scale-[1.03]"
            />
          </span>
          <span className="mt-2 block px-0.5 pb-1.5 font-display text-[13px] italic leading-snug text-muted">
            {tourName}
          </span>
        </Link>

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
                <p className={`mt-1.5 font-display text-[17px] italic ${annotationTone}`}>
                  {annotation}
                </p>
              ) : null}
            </div>
            {mark.kind === "stamp" ? (
              <TravelStamp status={mark.stamp} reduce={reduce} delay={revealDelay + 0.35} />
            ) : (
              <p
                className={`mt-1.5 shrink-0 text-right text-[10px] font-semibold uppercase leading-5 tracking-[0.18em] sm:text-[11px] ${TEXT_TONE[mark.tone]}`}
              >
                {mark.label}
              </p>
            )}
          </div>

          <div className="mt-6 space-y-1.5">
            <p className="font-display text-[17px] italic leading-snug text-charcoal">
              {formatDateRange(tour?.startDate, tour?.endDate)}
            </p>
            <p className="text-sm leading-6 text-muted">
              {booking.guestCount} {booking.guestCount === 1 ? "traveller" : "travellers"} ·{" "}
              {booking.guestCount} {booking.guestCount === 1 ? "seat" : "seats"}
              {tour?.meetingPoint ? <> · Departing from {tour.meetingPoint}</> : null}
            </p>
          </div>

          <div className="mt-auto flex flex-wrap items-end justify-between gap-4 pt-6 sm:mt-8">
            <p>
              <span className="block font-display text-sm italic text-muted">
                Total
              </span>
              <span className="mt-1.5 block font-display text-2xl leading-none text-forest-deep">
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