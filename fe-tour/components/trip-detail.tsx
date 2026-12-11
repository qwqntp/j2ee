"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { useReducedMotion } from "motion/react";
import {
  ApiError,
  cancelBooking,
  completeBooking,
  confirmBooking,
  getBooking,
  reconcileVnpayBooking,
  startVnpay,
} from "@/lib/api";
import { clearSession, ensureSession, useSession } from "@/lib/auth";
import {
  bookingStatusMark,
  canCancelBooking,
  canCompleteBooking,
  canViewInvoice,
  statusDescription,
  statusLabel,
} from "@/lib/bookings";
import { formatDate, formatDateRange, formatDuration, formatPrice } from "@/lib/format";
import { publishFlash } from "@/lib/flash";
import { registerUserRequest } from "@/lib/user-state";
import { tourFallbackImage } from "@/lib/tour-images";
import type { Booking } from "@/lib/types";
import { openVnpayCheckout, vnpayCheckoutEnabled, vnpayReconcileError, vnpayReconcileNotice } from "@/lib/vnpay";
import type { VnpayReconcileNotice } from "@/lib/vnpay";
import { EmptyState } from "./empty-state";
import { IconArrowRight, IconChevronLeft } from "./icons";
import { TripDetailSkeleton } from "./skeleton";
import { TourImage } from "./tour-image";
import { TourRatings } from "./tour-ratings";
import { TravelStamp } from "./travel-stamp";
import { canRateBooking } from "@/lib/tour-ratings";

const MARK_TONE = {
  pending: "text-terracotta",
  confirmed: "text-forest",
  cancelled: "text-[#A34F3D]/80",
  neutral: "text-muted",
} as const;

export function TripDetail({
  bookingId,
  basePath = "/my-trips",
}: {
  bookingId: number;
  basePath?: string;
}) {
  const router = useRouter();
  const reduce = useReducedMotion();
  const session = useSession();
  const [booking, setBooking] = useState<Booking | null>(null);
  const [loading, setLoading] = useState(true);
  const [missing, setMissing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [confirming, setConfirming] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);
  const [cancelConflict, setCancelConflict] = useState<string | null>(null);
  const [advancing, setAdvancing] = useState(false);
  const [advanceError, setAdvanceError] = useState<string | null>(null);
  const [paying, setPaying] = useState(false);
  const [paymentError, setPaymentError] = useState<string | null>(null);
  const [checkingPayment, setCheckingPayment] = useState(false);
  const [reconcileNotice, setReconcileNotice] = useState<VnpayReconcileNotice | null>(null);
  const [paymentBlocked, setPaymentBlocked] = useState(false);
  const paymentInFlight = useRef(false);
  const confirmRef = useRef<HTMLButtonElement>(null);
  const loginHref = `/login?next=${encodeURIComponent(`${basePath}/${bookingId}`)}`;
  const accountId = session?.account.id ?? null;

  useEffect(() => {
    const controller = new AbortController();
    const untrack = registerUserRequest(controller);
    let active = true;

    async function load() {
      setBooking(null);
      setLoading(true);
      setMissing(false);
      setError(null);

      const current = await ensureSession();
      if (!active || controller.signal.aborted) return;
      if (!current) {
        setLoading(false);
        router.replace(loginHref);
        return;
      }

      try {
        const result = await getBooking(current.accessToken, bookingId, controller.signal);
        if (!active || controller.signal.aborted) return;
        setBooking(result);
        setError(null);
        setLoading(false);
      } catch (err) {
        if (!active || controller.signal.aborted) return;
        if (err instanceof ApiError && err.status === 401) {
          clearSession();
          router.replace(loginHref);
          return;
        }
        if (err instanceof ApiError && err.status === 404) {
          setMissing(true);
          setError("This trip is not in your account. It may have been removed.");
          setLoading(false);
          return;
        }
        setError(
          err instanceof ApiError
            ? err.message
            : "Could not reach the booking service. Try again.",
        );
        setLoading(false);
      }
    }

    void load();
    return () => {
      active = false;
      untrack();
      controller.abort();
    };
  }, [accountId, bookingId, loginHref, reloadKey, router]);

  useEffect(() => {
    if (!loading && session === null) {
      router.replace(loginHref);
    }
  }, [loading, session, loginHref, router]);

  useEffect(() => {
    if (confirming) confirmRef.current?.focus();
  }, [confirming]);

  function retry() {
    setLoading(true);
    setError(null);
    setReloadKey((key) => key + 1);
  }

  async function handleVnpay() {
    if (!booking || paymentInFlight.current) return;
    paymentInFlight.current = true;
    setPaying(true);
    setPaymentError(null);
    setReconcileNotice(null);
    setPaymentBlocked(false);
    try {
      const current = await ensureSession();
      if (!current) {
        router.replace(loginHref);
        return;
      }
      const result = await openVnpayCheckout(
        booking.id,
        () => startVnpay(current.accessToken, booking.id),
        (url) => window.location.assign(url),
      );
      if (result.error) setPaymentError(result.error);
    } finally {
      paymentInFlight.current = false;
      setPaying(false);
    }
  }

  async function handleCheckPayment() {
    if (!booking || paymentInFlight.current) return;
    paymentInFlight.current = true;
    setCheckingPayment(true);
    setPaymentError(null);
    try {
      const current = await ensureSession();
      if (!current) {
        router.replace(loginHref);
        return;
      }
      const checked = await reconcileVnpayBooking(current.accessToken, booking.id);
      const notice = vnpayReconcileNotice(checked);
      setReconcileNotice(notice);
      setPaymentBlocked(notice.tone === "pending");
      if (notice.tone !== "pending") setCancelConflict(null);
      try {
        // Reflect a settlement or a released attempt without a full page skeleton.
        setBooking(await getBooking(current.accessToken, booking.id));
      } catch {
        // The reconcile answer is still valid; a refresh will re-read the booking.
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        clearSession();
        router.replace(loginHref);
        return;
      }
      setPaymentError(vnpayReconcileError(err));
    } finally {
      paymentInFlight.current = false;
      setCheckingPayment(false);
    }
  }

  async function handleLifecycle(action: "confirm" | "complete") {
    if (!booking || advancing) return;
    setAdvancing(true);
    setAdvanceError(null);

    try {
      const current = await ensureSession();
      if (!current) {
        router.replace(loginHref);
        return;
      }
      const updated =
        action === "confirm"
          ? await confirmBooking(current.accessToken, booking.id)
          : await completeBooking(current.accessToken, booking.id);
      setBooking({ ...booking, status: updated.status });
      publishFlash(
        action === "confirm"
          ? "Booking confirmed. Seats are secured."
          : "Trip marked as completed. Enjoy the memories.",
      );
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        clearSession();
        router.replace(loginHref);
        return;
      }
      setAdvanceError(
        err instanceof ApiError
          ? err.message
          : "Could not update the booking. Try again.",
      );
    } finally {
      setAdvancing(false);
    }
  }

  async function handleCancel() {
    if (!booking || cancelling) return;
    setCancelling(true);
    setCancelError(null);
    setCancelConflict(null);

    try {
      const current = await ensureSession();
      if (!current) {
        router.replace(loginHref);
        return;
      }
      const updated = await cancelBooking(current.accessToken, booking.id);
      setBooking(updated);
      setConfirming(false);
      publishFlash("Booking cancelled. Your seats have been released.");
      try {
        // Re-read so the ticket header and the manage section render the same status.
        setBooking(await getBooking(current.accessToken, booking.id));
      } catch {
        // The cancel response already carries the new status; a later refresh can catch up.
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        clearSession();
        router.replace(loginHref);
        return;
      }
      if (err instanceof ApiError && err.status === 409) {
        setConfirming(false);
        setCancelConflict(
          err.message || "This booking can no longer be cancelled.",
        );
        setReloadKey((key) => key + 1);
        return;
      }
      setCancelError(
        err instanceof ApiError ? err.message : "Could not cancel this booking. Try again.",
      );
    } finally {
      setCancelling(false);
    }
  }

  if (loading) {
    return <TripDetailSkeleton />;
  }

  const backLabel = basePath === "/account/bookings" ? "My bookings" : "My trips";

  if (!booking) {
    return (
      <section className="shell py-16">
        <EmptyState
          title={missing ? "Trip not found." : "We could not load this trip."}
          description={
            error ??
            "The booking may have been removed, or the link may be incomplete. Your other trips are still here."
          }
          action={
            missing ? { href: basePath, label: `Back to ${backLabel.toLowerCase()}` } : undefined
          }
        />
        {!missing ? (
          <div className="mt-6 text-center">
            <button type="button" onClick={retry} className="btn-secondary">
              Try again
            </button>
          </div>
        ) : null}
      </section>
    );
  }

  const tour = booking.tour;
  const guestLabel = booking.guestCount === 1 ? "traveller" : "travellers";
  const seatLabel = booking.guestCount === 1 ? "seat" : "seats";
  const fallback = tour ? tourFallbackImage(tour.tourName) : null;
  const mark = bookingStatusMark(booking.status);

  return (
    <section className="shell py-8 sm:py-10">
      <nav aria-label="Breadcrumb" className="text-xs text-muted">
        <ol className="flex flex-wrap items-center gap-2">
          <li>
            <Link href={basePath} className="transition-colors hover:text-forest">
              {backLabel}
            </Link>
          </li>
          <li aria-hidden="true">/</li>
          <li aria-current="page" className="text-charcoal">
            {booking.bookingCode}
          </li>
        </ol>
      </nav>

      <div className="mt-7 grid gap-8 lg:grid-cols-[minmax(0,1fr)_21rem] lg:items-start lg:gap-10 xl:grid-cols-[minmax(0,1fr)_23rem]">
        <div className="min-w-0">
          <article className="relative border border-forest/25 bg-[#fffdf6] shadow-[0_28px_60px_-44px_rgba(38,51,45,0.5)]">
            <header className="px-6 pb-7 pt-6 sm:px-9 sm:pb-9 sm:pt-8">
              <div className="flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
                <div>
                  <p className="text-[9px] font-semibold uppercase tracking-[0.26em] text-terracotta">
                    Hành Trình · Travel ticket
                  </p>
                  <p className="mt-1.5 text-[9px] uppercase tracking-[0.2em] text-forest/60">
                    Việt Nam · A record of departures
                  </p>
                </div>
                <div className="ml-auto text-right">
                  <p className="text-[9px] font-semibold uppercase tracking-[0.2em] text-muted">
                    Booking reference
                  </p>
                  <p className="mt-1 font-display text-lg tracking-[0.06em] text-forest-deep">
                    {booking.bookingCode}
                  </p>
                </div>
              </div>

              <div className="mt-6 flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
                <div className="min-w-0 flex-1 basis-full sm:basis-0">
                  <h1 className="max-w-2xl font-display text-3xl leading-[1.02] tracking-tight text-forest-deep sm:text-4xl">
                    {tour?.tourName ?? `Booking ${booking.bookingCode}`}
                  </h1>
                  <p className="mt-3 max-w-xl text-sm leading-6 text-muted">
                    {statusDescription(booking.status)}
                  </p>
                </div>
                {mark.kind === "stamp" ? (
                  <TravelStamp status={mark.stamp} reduce={reduce} className="ml-auto" />
                ) : (
                  <p
                    className={`ml-auto shrink-0 text-right text-[10px] font-semibold uppercase leading-5 tracking-[0.18em] sm:text-[11px] ${MARK_TONE[mark.tone]}`}
                  >
                    {mark.label}
                  </p>
                )}
              </div>

              <div className="mt-7 grid grid-cols-[1fr_auto_1fr] items-end gap-3 border-t border-dashed border-forest/20 pt-5">
                <div>
                  <p className="text-[9px] font-semibold uppercase tracking-[0.2em] text-muted">
                    Departs
                  </p>
                  <p className="mt-1.5 font-display text-base leading-tight text-forest-deep sm:text-lg">
                    {tour ? formatDate(tour.startDate) : "To be confirmed"}
                  </p>
                </div>
                <div aria-hidden="true" className="flex items-center gap-1.5 pb-2 text-forest/35">
                  <span className="size-1 rounded-full bg-current" />
                  <span className="w-8 border-t border-dashed border-current sm:w-14" />
                  <span className="size-1 rounded-full bg-current" />
                </div>
                <div className="text-right">
                  <p className="text-[9px] font-semibold uppercase tracking-[0.2em] text-muted">
                    Returns
                  </p>
                  <p className="mt-1.5 font-display text-base leading-tight text-forest-deep sm:text-lg">
                    {tour ? formatDate(tour.endDate) : "To be confirmed"}
                  </p>
                </div>
              </div>

              <p className="mt-4 flex flex-wrap gap-x-5 gap-y-1.5 text-[9.5px] font-semibold uppercase tracking-[0.16em] text-muted">
                <span>{formatDuration(tour?.startDate, tour?.endDate)}</span>
                <span>
                  {booking.guestCount} {guestLabel} · {booking.guestCount} {seatLabel}
                </span>
                <span>Booked {formatDate(booking.createdAt)}</span>
              </p>
            </header>

            <TicketPerforation />

            <section className="px-6 pb-8 pt-1 sm:px-9 sm:pb-9">
              <CouponLabel index="Coupon 01" title="The journey" />
              <div className="mt-5 grid gap-6 sm:grid-cols-[minmax(0,14rem)_1fr] sm:items-center">
                {tour ? (
                  <figure className="-rotate-[1deg] bg-white p-2 shadow-[0_16px_30px_-26px_rgba(38,51,45,0.6)]">
                    <div className="relative aspect-[4/3] overflow-hidden bg-sage/20">
                      <TourImage
                        src={tour.imageUrl}
                        alt={tour.tourName}
                        fallbackSrc={fallback}
                        className="absolute inset-0 h-full w-full"
                      />
                    </div>
                    <figcaption className="block px-0.5 pb-1 pt-2 font-display text-[12px] italic leading-snug text-muted">
                      {tour.tourName}
                    </figcaption>
                  </figure>
                ) : null}
                <dl className="space-y-3 text-sm">
                  <div className="flex justify-between gap-4 border-b border-dashed border-forest/15 pb-3">
                    <dt className="text-muted">Dates</dt>
                    <dd className="text-right font-medium">
                      {formatDateRange(tour?.startDate, tour?.endDate)}
                    </dd>
                  </div>
                  <div className="flex justify-between gap-4 border-b border-dashed border-forest/15 pb-3">
                    <dt className="text-muted">Duration</dt>
                    <dd className="text-right font-medium">
                      {formatDuration(tour?.startDate, tour?.endDate)}
                    </dd>
                  </div>
                  <div className="flex justify-between gap-4 border-b border-dashed border-forest/15 pb-3">
                    <dt className="text-muted">Meeting point</dt>
                    <dd className="max-w-[16rem] text-right font-medium">
                      {tour?.meetingPoint ?? "Confirmed on booking"}
                    </dd>
                  </div>
                  <div className="flex justify-between gap-4">
                    <dt className="text-muted">Departure</dt>
                    <dd className="text-right font-medium">
                      {tour ? statusLabel(tour.departureStatus) : "To be confirmed"}
                    </dd>
                  </div>
                </dl>
              </div>
            </section>

            <TicketPerforation />

            <section className="px-6 pb-8 pt-1 sm:px-9 sm:pb-9">
              <CouponLabel
                index="Coupon 02"
                title="Travellers"
                aside={`${booking.guestCount} ${seatLabel} reserved`}
              />

              {booking.travelers.length ? (
                <ul className="mt-4 divide-y divide-dashed divide-forest/15 border-t border-dashed border-forest/15">
                  {booking.travelers.map((traveler) => (
                    <li key={traveler.id} className="py-3 text-sm">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-medium">{traveler.name}</span>
                        <span className="text-muted">
                          {[traveler.phone, traveler.email].filter(Boolean).join(" · ") ||
                            "No contact details"}
                        </span>
                      </div>
                      {traveler.dateOfBirth || traveler.gender || traveler.idDocument ? (
                        <p className="mt-1 text-xs text-muted">
                          {[
                            traveler.gender
                              ? traveler.gender.charAt(0) +
                                traveler.gender.slice(1).toLowerCase()
                              : null,
                            traveler.dateOfBirth
                              ? `Born ${formatDate(traveler.dateOfBirth)}`
                              : null,
                            traveler.idDocument ? `ID ${traveler.idDocument}` : null,
                          ]
                            .filter(Boolean)
                            .join(" · ")}
                        </p>
                      ) : null}
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="mt-4 text-sm leading-6 text-muted">
                  Traveller names were not captured for this booking. Contact details added at
                  checkout appear in the booking note below.
                </p>
              )}
            </section>

            <TicketPerforation />

            <section className="px-6 pb-8 pt-1 sm:px-9 sm:pb-9">
              <CouponLabel index="Coupon 03" title="Fare" />
              <dl className="mt-4 space-y-3 text-sm">
                <div className="flex justify-between gap-4 border-b border-dashed border-forest/15 pb-3">
                  <dt className="text-muted">Unit price</dt>
                  <dd className="font-medium">{formatPrice(booking.unitPrice)}</dd>
                </div>
                <div className="flex justify-between gap-4 border-b border-dashed border-forest/15 pb-3">
                  <dt className="text-muted">
                    {booking.guestCount} × {seatLabel}
                  </dt>
                  <dd className="font-medium">{formatPrice(booking.subtotal)}</dd>
                </div>
                {booking.discountAmount > 0 ? (
                  <div className="flex justify-between gap-4 border-b border-dashed border-forest/15 pb-3 text-terracotta">
                    <dt>Discount{booking.promotion ? ` (${booking.promotion.code})` : ""}</dt>
                    <dd className="font-medium">−{formatPrice(booking.discountAmount)}</dd>
                  </div>
                ) : null}
                <div className="flex justify-between gap-4 pt-1 text-base">
                  <dt className="font-semibold">Total</dt>
                  <dd className="font-semibold text-forest">
                    {formatPrice(booking.totalAmount)}
                  </dd>
                </div>
              </dl>
              <p className="mt-4 border-t border-forest/15 pt-3 text-xs leading-5 text-muted">
                {booking.status === "PENDING"
                  ? "Complete payment to secure this booking."
                  : booking.status === "PAID"
                    ? "Payment received in full."
                    : booking.status === "CONFIRMED"
                      ? "Confirmed. Your seats are secured."
                      : booking.status === "COMPLETED"
                        ? "Trip completed."
                        : "This page shows the booking status on record."}
              </p>
            </section>

            {booking.note ? (
              <>
                <TicketPerforation />
                <section className="px-6 pb-8 pt-1 sm:px-9 sm:pb-9">
                  <CouponLabel index="Coupon 04" title="Remarks" />
                  <p className="mt-4 whitespace-pre-line text-sm leading-7 text-muted">
                    {booking.note}
                  </p>
                </section>
              </>
            ) : null}
          </article>

          {tour && canRateBooking(booking.status, tour.endDate) ? (
            <div className="mt-8">
              <TourRatings key={tour.tourId} tourId={tour.tourId} bookingId={booking.id} />
            </div>
          ) : null}
        </div>

        <aside>
          <div className="relative lg:-rotate-[0.8deg]">
            <span
              aria-hidden="true"
              className="memorandum-pin-shadow absolute left-1/2 top-0 z-[9] -translate-x-1/2 translate-y-[0.2rem] rotate-[-2deg]"
            />
            <span
              aria-hidden="true"
              className="memorandum-pin absolute left-1/2 top-0 z-10 -translate-x-1/2 -translate-y-1/2"
            />
            <div className="memorandum-paper relative px-5 pb-7 pt-6 sm:px-7 sm:pt-7">
              <svg
                aria-hidden="true"
                viewBox="0 0 240 240"
                fill="none"
                stroke="currentColor"
                strokeWidth="1"
                className="memorandum-watermark"
              >
                <path d="M40 166c-8-25 10-52 39-61 31-10 66 1 79 22 13 22 1 49-27 60-29 12-62 8-79-2-7-4-10-10-12-19Z" />
                <path d="M57 161c-6-18 9-38 31-45 25-8 52 0 62 16 11 17 2 39-20 48-23 10-49 7-62-1-6-3-9-9-11-18Z" />
                <path d="M76 156c-4-12 7-26 22-31 18-5 36 0 43 11 8 12 1 27-14 33-16 7-34 5-43-1-4-2-7-6-8-12Z" />
                <path d="M96 151c-3-7 4-15 13-18 10-3 21 0 25 7 5 7 1 15-8 19-9 4-20 3-25-1-2-1-4-4-5-7Z" />
                <path d="M121 183c18-4 31-15 38-29M54 196c22 6 51 5 76-3" />
              </svg>
              <div className="relative z-10">
                <header className="memorandum-letterhead">
                  <p className="memorandum-bureau">HÀNH TRÌNH · TRAVEL BUREAU</p>
                  {booking.bookingCode ? (
                    <p className="memorandum-ref">REF. {booking.bookingCode}</p>
                  ) : null}
                </header>
                <div aria-hidden="true" className="memorandum-rule" />
                <div className="mt-6">
                  <p className="memorandum-kicker">Travel memorandum</p>
                  <h2 className="memorandum-title">Manage Booking</h2>
                  <p className="mt-2 text-xs leading-5 text-muted">
                    Payment and trip controls for this ticket.
                  </p>
                </div>

          {cancelConflict ? (
            <div
              role="alert"
              className="mt-5 border-l-2 border-terracotta bg-terracotta/10 px-4 py-3"
            >
              <p className="font-medium text-terracotta">
                This booking can no longer be cancelled.
              </p>
              <p className="mt-1 text-sm leading-6 text-muted">{cancelConflict}</p>
              <p className="mt-2 text-sm leading-6 text-muted">
                The latest booking status is shown on this page.
              </p>
              {booking.status === "PENDING" ? (
                <button
                  type="button"
                  onClick={() => { void handleCheckPayment(); }}
                  disabled={checkingPayment || paying}
                  className="btn-secondary mt-3"
                >
                  {checkingPayment ? "Checking…" : "Check payment status"}
                </button>
              ) : null}
            </div>
          ) : null}

          {booking.status === "PENDING" ? (
            <section className="memorandum-section">
              <p className="memorandum-label memorandum-label--terracotta">Payment pending</p>
              <p className="mt-2 text-sm leading-6 text-muted">
                Your seats are held. This booking stays pending until payment is confirmed.
              </p>
              {paymentError ? (
                <p role="alert" className="mt-3 text-sm text-charcoal">{paymentError}</p>
              ) : null}
              {reconcileNotice ? (
                <p
                  role={reconcileNotice.tone === "success" || reconcileNotice.tone === "clear"
                    ? "status" : "alert"}
                  className={`mt-3 text-sm ${
                    reconcileNotice.tone === "success" ? "text-forest"
                      : reconcileNotice.tone === "failed" ? "text-terracotta"
                        : "text-charcoal"
                  }`}
                >
                  {reconcileNotice.message}
                </p>
              ) : null}
              {booking.totalAmount > 0 && vnpayCheckoutEnabled() ? (
                <button
                  type="button"
                  onClick={handleVnpay}
                  disabled={paying || checkingPayment || paymentBlocked}
                  className="btn-primary mt-4 w-full"
                >
                  {paying ? "Opening VNPay…" : paymentBlocked ? "Waiting for VNPay" : "Pay with VNPay"}
                  <IconArrowRight className="h-4 w-4" />
                </button>
              ) : null}
              <button
                type="button"
                onClick={() => { void handleCheckPayment(); }}
                disabled={checkingPayment || paying}
                className="btn-secondary mt-2 w-full"
              >
                {checkingPayment ? "Checking…" : "Check payment status"}
              </button>
            </section>
          ) : booking.status === "PAID" ? (
            <section className="memorandum-section">
              <p className="memorandum-label memorandum-label--forest">Payment received</p>
              <p className="mt-2 text-sm leading-6 text-muted">
                Paid in full. Confirm the booking to secure the trip.
              </p>
              {advanceError ? (
                <p role="alert" className="mt-3 text-sm text-terracotta">
                  {advanceError}
                </p>
              ) : null}
              <div className="mt-4 flex flex-col gap-2">
                <button
                  type="button"
                  onClick={() => handleLifecycle("confirm")}
                  disabled={advancing}
                  className="btn-primary w-full"
                >
                  {advancing ? "Confirming…" : "Confirm booking"}
                  <IconArrowRight className="h-4 w-4" />
                </button>
                {canViewInvoice(booking) ? (
                  <Link href={`/invoices/${booking.id}`} className="memorandum-doc-link mt-1">
                    View invoice
                    <IconArrowRight className="h-3.5 w-3.5" />
                  </Link>
                ) : null}
              </div>
            </section>
          ) : booking.status === "CONFIRMED" ? (
            <section className="memorandum-section">
              <p className="memorandum-label memorandum-label--forest">Booking confirmed</p>
              <p className="mt-2 text-sm leading-6 text-muted">
                Your seats are secured. Once the trip is over, you can mark the booking
                completed.
              </p>
              {advanceError ? (
                <p role="alert" className="mt-3 text-sm text-terracotta">
                  {advanceError}
                </p>
              ) : null}
              <div className="mt-4 flex flex-col gap-2">
                {canCompleteBooking(booking) ? (
                  <button
                    type="button"
                    onClick={() => handleLifecycle("complete")}
                    disabled={advancing}
                    className="btn-primary w-full"
                  >
                    {advancing ? "Completing…" : "Mark trip completed"}
                    <IconArrowRight className="h-4 w-4" />
                  </button>
                ) : (
                  <p className="text-sm leading-6 text-muted">
                    You can mark the trip completed after it ends
                    {booking.tour?.endDate ? ` on ${formatDate(booking.tour.endDate)}` : ""}.
                  </p>
                )}
                {canViewInvoice(booking) ? (
                  <Link href={`/invoices/${booking.id}`} className="memorandum-doc-link mt-1">
                    View invoice
                    <IconArrowRight className="h-3.5 w-3.5" />
                  </Link>
                ) : null}
              </div>
            </section>
          ) : booking.status === "COMPLETED" ? (
            <section className="memorandum-section">
              <p className="memorandum-status">
                <span aria-hidden="true" className="memorandum-status__check">✓</span>
                Trip completed
              </p>
              <p className="mt-2 text-sm leading-6 text-muted">
                This journey is complete. Your invoice is available below.
              </p>
              <Link href={`/invoices/${booking.id}`} className="memorandum-doc-link mt-4">
                View invoice
                <IconArrowRight className="h-3.5 w-3.5" />
              </Link>
            </section>
          ) : null}

          {canCancelBooking(booking) ? (
            <section className="memorandum-section">
              <p className="memorandum-label memorandum-label--terracotta">Need to change plans?</p>
              {confirming ? (
                <div role="alert">
                  <p className="mt-2 text-sm leading-6 text-muted">
                    Cancel this booking? The {booking.guestCount} {seatLabel} will be released
                    and cannot be reserved again from here.
                  </p>
                  {cancelError ? (
                    <p className="mt-2 text-sm text-terracotta">{cancelError}</p>
                  ) : null}
                  <div className="mt-4 flex flex-wrap gap-2">
                    <button
                      ref={confirmRef}
                      type="button"
                      onClick={handleCancel}
                      disabled={cancelling}
                      className="inline-flex min-h-11 items-center justify-center rounded-[3px] bg-terracotta px-5 py-2 text-sm font-medium text-white transition-colors hover:bg-terracotta/90 disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      {cancelling ? "Cancelling…" : "Yes, cancel booking"}
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setConfirming(false);
                        setCancelError(null);
                      }}
                      disabled={cancelling}
                      className="btn-secondary"
                    >
                      Keep booking
                    </button>
                  </div>
                </div>
              ) : (
                <>
                  <p className="mt-2 text-sm leading-6 text-muted">
                    Pending bookings can be cancelled before payment. Your seats will be
                    released.
                  </p>
                  <button
                    type="button"
                    onClick={() => setConfirming(true)}
                    className="mt-4 inline-flex min-h-11 items-center justify-center rounded-[3px] border border-terracotta/40 px-5 py-2 text-sm font-medium text-terracotta transition-colors hover:bg-terracotta/10"
                  >
                    Cancel booking
                  </button>
                </>
              )}
            </section>
          ) : booking.status === "PAID" || booking.status === "CONFIRMED" ? (
            <section className="memorandum-section">
              <p className="memorandum-label">Cancellation unavailable</p>
              <p className="mt-2 text-sm leading-6 text-muted">
                Paid and confirmed bookings cannot be cancelled because refunds are not supported.
              </p>
            </section>
          ) : booking.status === "CANCELLED" ? (
            <section className="memorandum-section">
              <p className="memorandum-label">Cancelled</p>
              <p className="mt-2 text-sm leading-6 text-muted">
                This booking is closed and its seats have been released.
              </p>
              <Link href="/tours" className="memorandum-doc-link mt-4">
                Find another journey
                <IconArrowRight className="h-3.5 w-3.5" />
              </Link>
            </section>
          ) : (
            <section className="memorandum-section">
              <p className="memorandum-label memorandum-label--forest">Need help?</p>
              <p className="mt-2 text-sm leading-6 text-muted">
                To change a paid or confirmed booking, talk to us and we will find the best
                option.
              </p>
              <a
                href="mailto:hello@hanhtrinh.example"
                className="memorandum-doc-link memorandum-doc-link--quiet mt-1"
              >
                Contact us
                <IconArrowRight className="h-4 w-4" />
              </a>
            </section>
          )}

              <div className="memorandum-actions">
                {tour ? (
                  <Link href={`/tours/${tour.tourId}`} className="memorandum-primary group">
                    <span>View journey</span>
                    <IconArrowRight className="h-4 w-4 transition-transform duration-200 group-hover:translate-x-1" />
                  </Link>
                ) : null}

                <Link href={basePath} className="memorandum-back mt-2">
                  <IconChevronLeft className="h-3.5 w-3.5" />
                  Back to {backLabel.toLowerCase()}
                </Link>
              </div>
              </div>
            </div>
          </div>
        </aside>
      </div>
    </section>
  );
}

function TicketPerforation() {
  return (
    <div aria-hidden="true" className="relative h-6">
      <span className="absolute inset-x-7 top-1/2 -translate-y-1/2 border-t border-dashed border-forest/20" />
      <span className="absolute -left-[9px] top-1/2 size-[18px] -translate-y-1/2 rounded-full bg-ivory" />
      <span className="absolute -right-[9px] top-1/2 size-[18px] -translate-y-1/2 rounded-full bg-ivory" />
    </div>
  );
}

function CouponLabel({
  index,
  title,
  aside,
}: {
  index: string;
  title: string;
  aside?: string;
}) {
  return (
    <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
      <p className="text-[9px] font-semibold uppercase tracking-[0.24em] text-terracotta">
        {index}
      </p>
      <h2 className="font-display text-lg italic leading-none text-forest-deep">{title}</h2>
      <span
        aria-hidden="true"
        className="hidden h-px min-w-6 flex-1 translate-y-[-0.15em] bg-forest/15 sm:block"
      />
      {aside ? (
        <p className="text-[10px] font-semibold uppercase tracking-[0.16em] text-muted">
          {aside}
        </p>
      ) : null}
    </div>
  );
}
