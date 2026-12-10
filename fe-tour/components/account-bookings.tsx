"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { motion, useReducedMotion } from "motion/react";
import { ApiError, listBookings } from "@/lib/api";
import {
  CUSTOMER_BOOKING_TABS,
  customerStatusToFilter,
  type CustomerBookingTab,
} from "@/lib/booking-list";
import { clearSession, ensureSession, useSession } from "@/lib/auth";
import { MOTION_EASE } from "@/lib/motion/config";
import { registerUserRequest } from "@/lib/user-state";
import type { Booking } from "@/lib/types";
import { EmptyState } from "./empty-state";
import { IconChevronLeft, IconChevronRight } from "./icons";
import { MyTripsSkeleton } from "./skeleton";
import { TripCard } from "./trip-card";

const BASE_PATH = "/account/bookings";
const PAGE_SIZE = 10;
const loginHref = `/login?next=${encodeURIComponent(BASE_PATH)}`;

export function AccountBookings() {
  const reduce = useReducedMotion();
  const router = useRouter();
  const session = useSession();
  const [bookings, setBookings] = useState<Booking[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  // Keep the shell (count row, tabs) mounted after the first load so a tab change never swaps it for a skeleton.
  const [ready, setReady] = useState(false);
  const [statusTab, setStatusTab] = useState<CustomerBookingTab>("All");
  const accountId = session?.account.id ?? null;

  useEffect(() => {
    const controller = new AbortController();
    const untrack = registerUserRequest(controller);
    let active = true;

    async function load() {
      setLoading(true);
      setError(null);
      const current = await ensureSession();
      if (!active || controller.signal.aborted) return;
      if (!current) {
        setLoading(false);
        router.replace(loginHref);
        return;
      }

      try {
        const result = await listBookings(
          current.accessToken,
          page,
          PAGE_SIZE,
          { status: customerStatusToFilter(statusTab) },
          controller.signal,
        );
        if (!active || controller.signal.aborted) return;
        setBookings(result.content);
        setTotalPages(result.totalPages);
        setTotalElements(result.totalElements);
        setError(null);
      } catch (err) {
        if (!active || controller.signal.aborted) return;
        if (err instanceof ApiError && err.status === 401) {
          clearSession();
          router.replace(loginHref);
          return;
        }
        setBookings([]);
        setTotalPages(0);
        setTotalElements(0);
        setError(
          err instanceof ApiError
            ? err.message
            : "Could not reach the booking service. Try again.",
        );
      } finally {
        if (active) {
          setLoading(false);
          setReady(true);
        }
      }
    }

    void load();
    return () => {
      active = false;
      untrack();
      controller.abort();
    };
  }, [accountId, page, reloadKey, router, statusTab]);

  useEffect(() => {
    if (!loading && session === null) {
      router.replace(loginHref);
    }
  }, [loading, session, router]);

  if (!ready) {
    return <MyTripsSkeleton />;
  }

  // One 44px ledger rule per tab row; the active tab's ivory border cuts its own rule.
  const statusTabs = (
    <div
      role="tablist"
      aria-label="Journal status"
      className="mt-8 flex flex-wrap items-end bg-[repeating-linear-gradient(to_bottom,transparent_0_43px,#214e4540_43px_44px)]"
    >
      {CUSTOMER_BOOKING_TABS.map((tab) => {
        const active = statusTab === tab;
        return (
          <button
            key={tab}
            type="button"
            role="tab"
            aria-selected={active}
            onClick={() => {
              setStatusTab(tab);
              setPage(0);
            }}
            className={`relative inline-flex min-h-11 shrink-0 items-center border border-transparent border-l-forest/10 px-3 pt-3 pb-2.5 text-[10.5px] font-semibold uppercase tracking-[0.16em] transition-colors first:border-l-transparent sm:px-4 sm:text-[11px] ${
              active
                ? "border-forest/25 border-b-ivory bg-ivory text-forest-deep"
                : "text-muted hover:text-forest"
            }`}
          >
            {tab}
            {active ? (
              <motion.span
                layoutId="bookings-status-tab"
                aria-hidden="true"
                className="absolute inset-x-0 top-0 h-[2px] bg-terracotta"
                transition={{ duration: reduce ? 0 : 0.25, ease: MOTION_EASE }}
              />
            ) : null}
          </button>
        );
      })}
    </div>
  );

  const outOfRange = bookings.length === 0 && totalElements > 0;
  const countLabel =
    totalElements === 1
      ? "01 journal entry"
      : `${String(totalElements).padStart(2, "0")} journal entries`;

  return (
    <div>
      {totalElements > 0 ? (
        <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
          <p className="eyebrow shrink-0 text-terracotta">{countLabel}</p>
          <span
            aria-hidden="true"
            className="hidden min-w-8 flex-1 translate-y-[-0.2em] border-b border-dotted border-forest/30 sm:block"
          />
          <p className="shrink-0 text-[10px] font-semibold uppercase tracking-[0.18em] text-muted">
            Newest first
          </p>
        </div>
      ) : null}

      {statusTabs}

      {loading ? (
        <div className="mt-8">
          <MyTripsSkeleton compact />
        </div>
      ) : error ? (
        <div role="alert" className="mt-8 border-l-2 border-terracotta bg-terracotta/10 px-4 py-4">
          <p className="font-medium text-terracotta">We could not load your journal.</p>
          <p className="mt-1 text-sm leading-6 text-muted">{error}</p>
          <button
            type="button"
            onClick={() => setReloadKey((key) => key + 1)}
            className="btn-secondary btn-rect mt-4"
          >
            Try again
          </button>
        </div>
      ) : totalElements === 0 ? (
        <div className="mt-6">
          <EmptyState
            title={statusTab === "All" ? "No journeys collected yet." : `No ${statusTab.toLowerCase()} journeys.`}
            description={
              statusTab === "All"
                ? "When you reserve seats on a departure, the booking will appear here with its travelers, status and total."
                : "No bookings match this status. Choose another tab to see your other journeys."
            }
            action={{ href: "/tours", label: "Browse journeys" }}
          />
        </div>
      ) : outOfRange ? (
        <div className="mt-8">
          <EmptyState
            title="No entries on this page."
            description="This page is past the end of your journal."
            action={{ href: BASE_PATH, label: "First page" }}
          />
        </div>
      ) : (
        <div className="mt-2 divide-y divide-line">
          {bookings.map((booking, index) => (
            <TripCard
              key={booking.id}
              booking={booking}
              basePath={BASE_PATH}
              entryNumber={page * PAGE_SIZE + index + 1}
            />
          ))}
        </div>
      )}

      {!loading && !error && totalPages > 1 ? (
        <nav
          aria-label="Journal pages"
          className="mt-10 flex flex-wrap items-center justify-between gap-4 border-t border-line pt-6"
        >
          <p className="text-sm text-muted" aria-live="polite">
            Page {page + 1} of {totalPages}
          </p>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => setPage((current) => Math.max(0, current - 1))}
              disabled={page === 0}
              className="btn-secondary btn-rect min-h-11 px-4 py-2 disabled:cursor-not-allowed disabled:opacity-50"
            >
              <IconChevronLeft className="h-4 w-4" />
              Previous
            </button>
            <button
              type="button"
              onClick={() => setPage((current) => Math.min(totalPages - 1, current + 1))}
              disabled={page + 1 >= totalPages}
              className="btn-secondary btn-rect min-h-11 px-4 py-2 disabled:cursor-not-allowed disabled:opacity-50"
            >
              Next
              <IconChevronRight className="h-4 w-4" />
            </button>
          </div>
        </nav>
      ) : null}
    </div>
  );
}
