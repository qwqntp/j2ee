"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { useReducedMotion } from "motion/react";
import { ApiError, getBooking, getInvoiceByBooking, getMyInvoiceByBooking } from "@/lib/api";
import { clearSession, ensureSession, useSession } from "@/lib/auth";
import { CHECKOUT_PAYMENT_NOTICE } from "@/lib/checkout-copy";
import { registerUserRequest } from "@/lib/user-state";
import { formatDate, formatDateRange, formatPrice } from "@/lib/format";
import type { Booking, Invoice } from "@/lib/types";
import { EmptyState } from "./empty-state";
import { IconChevronLeft } from "./icons";
import { TravelStamp } from "./travel-stamp";
import { useOptionalAdminAccess } from "./admin-gate";
import { AdminPageHeading } from "./admin/admin-ui";
import { AdminInvoiceSkeleton } from "./admin/admin-skeletons";

const ADMIN_HOME = "/admin";

type Props = {
  bookingId: number;
  mode?: "mine" | "admin";
  backHref?: string;
};

function CompassMark({ className = "" }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 48 48"
      fill="none"
      stroke="currentColor"
      strokeWidth="1"
      aria-hidden="true"
      className={className}
    >
      <circle cx="24" cy="24" r="19" />
      <circle cx="24" cy="24" r="14.5" opacity="0.55" />
      <path d="M24 6.5v4.2M24 37.3v4.2M6.5 24h4.2M37.3 24h4.2" strokeLinecap="round" />
      <path d="M24 12.4l3.4 8.2 8.2 3.4-8.2 3.4-3.4 8.2-3.4-8.2-8.2-3.4 8.2-3.4Z" />
      <circle cx="24" cy="24" r="1.5" />
    </svg>
  );
}

function PrintMark({ className = "" }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.5"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className={className}
    >
      <path d="M7 8V3.75h10V8" />
      <path d="M7 17H5.25A1.25 1.25 0 0 1 4 15.75v-5.5A1.25 1.25 0 0 1 5.25 9h13.5A1.25 1.25 0 0 1 20 10.25v5.5A1.25 1.25 0 0 1 18.75 17H17" />
      <rect x="7" y="14" width="10" height="6.25" />
      <path d="M16.75 11.75h.01" />
    </svg>
  );
}

export function InvoiceView({ bookingId, mode = "mine", backHref }: Props) {
  const router = useRouter();
  const isAdmin = mode === "admin";
  const adminGetSession = useOptionalAdminAccess()?.getSession;
  const session = useSession();
  const reduce = useReducedMotion();
  const accountId = session?.account.id ?? null;
  const [booking, setBooking] = useState<Booking | null>(null);
  const [invoice, setInvoice] = useState<Invoice | null>(null);
  const [loading, setLoading] = useState(true);
  const [missing, setMissing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const loginHref = `/login?next=${encodeURIComponent(`/invoices/${bookingId}`)}`;
  const backHrefValue = isAdmin ? (backHref ?? "/admin/invoices") : `/my-trips/${bookingId}`;
  const backLabel = isAdmin ? "Back to invoices" : "Back to trip details";

  useEffect(() => {
    const controller = new AbortController();
    const untrack = registerUserRequest(controller);
    let active = true;

    async function load() {
      setBooking(null);
      setInvoice(null);
      setMissing(false);
      setError(null);
      setLoading(true);

      const current = isAdmin ? await adminGetSession?.() : await ensureSession();
      if (!active || controller.signal.aborted) return;
      if (!current) {
        router.replace(isAdmin ? ADMIN_HOME : loginHref);
        return;
      }

      try {
        const [bookingResult, invoiceResult] = await Promise.all([
          getBooking(current.accessToken, bookingId, controller.signal),
          isAdmin
            ? getInvoiceByBooking(current.accessToken, bookingId, controller.signal)
            : getMyInvoiceByBooking(current.accessToken, bookingId, controller.signal),
        ]);
        if (!active || controller.signal.aborted) return;
        setBooking(bookingResult);
        setInvoice(invoiceResult);
        setLoading(false);
      } catch (err) {
        if (!active || controller.signal.aborted) return;
        if (err instanceof ApiError && err.status === 401) {
          clearSession();
          router.replace(isAdmin ? ADMIN_HOME : loginHref);
          return;
        }
        if (!isAdmin && err instanceof ApiError && err.status === 404) {
          setMissing(true);
          setLoading(false);
          return;
        }
        setError(err instanceof ApiError ? err.message : "Could not load the invoice.");
        setLoading(false);
      }
    }

    load();
    return () => {
      active = false;
      untrack();
      controller.abort();
    };
  }, [accountId, bookingId, loginHref, router, isAdmin, adminGetSession]);

  if (loading) {
    if (isAdmin) return <AdminInvoiceSkeleton />;
    return (
      <div className="shell py-16">
        <p className="text-sm text-muted">Loading your invoice…</p>
      </div>
    );
  }

  if (missing || error) {
    if (isAdmin) {
      return (
        <>
          <AdminPageHeading title="Invoice details" />
          <div className="admin-notice mt-5" role="alert">
            <p>{error ?? "We could not find an invoice for this booking."}</p>
            <Link href={backHrefValue} className="btn-secondary mt-3">{backLabel}</Link>
          </div>
        </>
      );
    }
    return (
      <div className="shell py-16">
        <EmptyState
          title={missing ? "Invoice not found" : "Could not load the invoice"}
          description={
            missing
              ? "We could not find an invoice for this booking yet. Invoices are created once payment is received."
              : (error ?? "Please try again.")
          }
          action={{ label: backLabel, href: backHrefValue }}
        />
      </div>
    );
  }

  if (!booking) {
    return null;
  }

  const tour = booking.tour;
  const paymentStatus = invoice?.status ?? booking.status;
  const paymentMethod = invoice?.paymentMethod || "Unknown";
  const paid = invoice?.status === "PAID";

  return (
    <div className={isAdmin ? "min-w-0" : "invoice-page shell py-10 sm:py-14"}>
      {isAdmin && (
        <div className="mb-5 print:hidden">
          <AdminPageHeading title="Invoice details" description={`Booking ${booking.bookingCode}`} />
        </div>
      )}

      <div className="mx-auto max-w-[52rem]">
        <div className="invoice-page-actions mb-6 flex flex-wrap items-center justify-between gap-3 print:hidden">
          <Link href={backHrefValue} className="invoice-action-back">
            <IconChevronLeft className="h-4 w-4" />
            {backLabel}
          </Link>
          <button type="button" onClick={() => window.print()} className="invoice-action-print">
            <PrintMark className="h-4 w-4" />
            Print invoice
          </button>
        </div>

        <article className="invoice-sheet">
          <svg
            aria-hidden="true"
            viewBox="0 0 260 260"
            fill="none"
            stroke="currentColor"
            strokeWidth="1"
            className="invoice-watermark"
          >
            <path d="M18 171c-8-33 18-69 58-82 43-14 92-2 111 27 20 30 8 66-29 86-37 20-88 18-115 2-12-7-21-18-25-33Z" />
            <path d="M43 167c-6-25 15-52 45-63 33-11 71-2 86 20 16 23 6 51-22 66-28 15-66 14-87 2-9-5-17-13-22-25Z" />
            <path d="M69 162c-4-18 11-37 32-45 24-8 51-1 62 14 11 16 4 36-16 47-20 10-47 10-62 1-7-4-12-9-16-17Z" />
            <path d="M96 157c-3-12 7-24 20-29 16-5 33-1 40 9 8 10 3 23-10 30-13 7-30 6-40 1-4-2-8-5-10-11Z" />
            <path d="M128 209c33-6 58-25 69-50M38 220c39 10 88 8 129-4" />
          </svg>

          <div className="invoice-sheet__body">
            <header className="invoice-letterhead">
              <div className="invoice-brand">
                <CompassMark className="invoice-brand__emblem" />
                <div>
                  <p className="invoice-brand__wordmark">Hành Trình</p>
                  <p className="invoice-brand__sub">Vietnam Travel Atelier</p>
                </div>
              </div>
              <div className="invoice-letterhead__meta">
                <p>Travel Bureau</p>
                <p>Official Document</p>
              </div>
            </header>

            <div aria-hidden="true" className="invoice-double-rule" />

            <section className="invoice-heading" aria-labelledby="invoice-title">
              <div className="invoice-heading__main">
                <h1 id="invoice-title" className="invoice-heading__title">Invoice</h1>
                <dl className="invoice-meta">
                  <div>
                    <dt>Invoice no.</dt>
                    <dd>{invoice ? invoice.id : "Pending"}</dd>
                  </div>
                  <div>
                    <dt>Booking ref.</dt>
                    <dd>{booking.bookingCode}</dd>
                  </div>
                  <div>
                    <dt>Issued</dt>
                    <dd>{invoice ? formatDate(invoice.createdAt) : "On payment"}</dd>
                  </div>
                </dl>
              </div>

              <div className="invoice-stamp-slot">
                {paid ? (
                  <TravelStamp status="PAID" reduce={reduce} />
                ) : (
                  <p className="invoice-status-note">
                    <span>Payment</span>
                    {paymentStatus}
                  </p>
                )}
              </div>
            </section>

            <section className="invoice-particulars" aria-labelledby="invoice-particulars-title">
              <h2 id="invoice-particulars-title" className="sr-only">
                Customer and journey particulars
              </h2>
              <dl className="invoice-fields">
                <div className="invoice-field">
                  <dt>Customer / Traveller</dt>
                  <dd className="invoice-field__value invoice-field__value--name">
                    {invoice?.customerName ?? "Guest"}
                  </dd>
                </div>

                {invoice?.customerEmail || invoice?.customerPhone ? (
                  <div className="invoice-field">
                    <dt>Contact</dt>
                    <dd className="invoice-field__value">
                      {invoice?.customerEmail ? (
                        <a href={`mailto:${invoice.customerEmail}`}>{invoice.customerEmail}</a>
                      ) : null}
                      {invoice?.customerPhone ? (
                        <a href={`tel:${invoice.customerPhone.replace(/\s+/g, "")}`}>
                          {invoice.customerPhone}
                        </a>
                      ) : null}
                    </dd>
                  </div>
                ) : null}

                {tour ? (
                  <>
                    <div className="invoice-field invoice-field--wide">
                      <dt>Journey / Tour</dt>
                      <dd className="invoice-field__value invoice-field__value--journey">
                        {tour.tourName}
                      </dd>
                    </div>
                    <div className="invoice-field">
                      <dt>Journey dates</dt>
                      <dd className="invoice-field__value">
                        {formatDateRange(tour.startDate, tour.endDate)}
                      </dd>
                    </div>
                    {tour.meetingPoint ? (
                      <div className="invoice-field">
                        <dt>Meeting point</dt>
                        <dd className="invoice-field__value">{tour.meetingPoint}</dd>
                      </div>
                    ) : null}
                  </>
                ) : null}
              </dl>
            </section>

            <section className="invoice-ledger" aria-labelledby="invoice-items-title">
              <h2 id="invoice-items-title" className="sr-only">Invoice items</h2>
              <table className="invoice-ledger__table">
                <caption className="sr-only">Journey charges and total</caption>
                <thead>
                  <tr>
                    <th scope="col">Description</th>
                    <th scope="col" className="invoice-cell--num invoice-cell--qty">Qty</th>
                    <th scope="col" className="invoice-cell--num invoice-cell--unit">Unit price</th>
                    <th scope="col" className="invoice-cell--num">Amount</th>
                  </tr>
                </thead>
                <tbody>
                  <tr>
                    <td className="invoice-cell--desc">
                      <span className="invoice-item-title">
                        Journey seats{tour ? ` — ${tour.tourName}` : ""}
                      </span>
                      <span className="invoice-item-meta">
                        {booking.guestCount} × {formatPrice(booking.unitPrice)} per seat
                      </span>
                    </td>
                    <td className="invoice-cell--num invoice-cell--qty">{booking.guestCount}</td>
                    <td className="invoice-cell--num invoice-cell--unit">
                      {formatPrice(booking.unitPrice)}
                    </td>
                    <td className="invoice-cell--num">{formatPrice(booking.subtotal)}</td>
                  </tr>

                  {booking.discountAmount > 0 ? (
                    <tr>
                      <td className="invoice-cell--desc invoice-cell--credit">
                        Discount{booking.promotion ? ` (${booking.promotion.code})` : ""}
                      </td>
                      <td className="invoice-cell--num invoice-cell--qty invoice-cell--credit">—</td>
                      <td className="invoice-cell--num invoice-cell--unit invoice-cell--credit">—</td>
                      <td className="invoice-cell--num invoice-cell--credit">
                        −{formatPrice(booking.discountAmount)}
                      </td>
                    </tr>
                  ) : null}

                  {invoice && invoice.serviceFee > 0 ? (
                    <tr>
                      <td className="invoice-cell--desc">Service fee</td>
                      <td className="invoice-cell--num invoice-cell--qty">1</td>
                      <td className="invoice-cell--num invoice-cell--unit">
                        {formatPrice(invoice.serviceFee)}
                      </td>
                      <td className="invoice-cell--num">{formatPrice(invoice.serviceFee)}</td>
                    </tr>
                  ) : null}

                  {invoice && invoice.taxAmount > 0 ? (
                    <tr>
                      <td className="invoice-cell--desc">Tax</td>
                      <td className="invoice-cell--num invoice-cell--qty">1</td>
                      <td className="invoice-cell--num invoice-cell--unit">
                        {formatPrice(invoice.taxAmount)}
                      </td>
                      <td className="invoice-cell--num">{formatPrice(invoice.taxAmount)}</td>
                    </tr>
                  ) : null}
                </tbody>
              </table>
              <div className="invoice-total">
                <span className="invoice-total-label">Total</span>
                <span className="invoice-total-value">
                  {formatPrice(invoice ? invoice.totalAmount : booking.totalAmount)}
                </span>
              </div>
            </section>

            <footer className="invoice-footer">
              <div className="invoice-footer__grid">
                <div>
                  <p className="invoice-label">Payment</p>
                  <p className="invoice-footer__line">
                    <span>Method</span>
                    {paymentMethod}
                  </p>
                  <p className="invoice-footer__line">
                    <span>Status</span>
                    {paymentStatus}
                  </p>
                </div>
                <div>
                  <p className="invoice-label">Support</p>
                  <p className="invoice-footer__line">
                    <a href="mailto:hello@hanhtrinh.example">hello@hanhtrinh.example</a>
                  </p>
                  <p className="invoice-footer__line">
                    <a href="tel:+842800000000">+84 28 0000 0000</a>
                  </p>
                </div>
              </div>

              <p className="invoice-note">{CHECKOUT_PAYMENT_NOTICE}</p>

              <div className="invoice-closing">
                <p>Thank you for travelling with Hành Trình.</p>
                <CompassMark className="invoice-closing__mark" />
              </div>
            </footer>
          </div>
        </article>
      </div>
    </div>
  );
}
