"use client";

import Link from "next/link";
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
        if (active) setLoading(false);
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

  if (loading) {
    return <MyTripsSkeleton />;
  }

  if (error) {
    return (
      <div role="alert" className="border-l-2 border-terracotta bg-terracotta/10 px-4 py-4">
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
    );
  }

  const statusTabs = (
    <div role="tablist" aria-label="Journal status" className="mt-8 flex flex-wrap items-center border-b border-forest/20">
      {CUSTOMER_BOOKING_TABS.map((tab) => (
        <button
          key={tab}
          type="button"
          role="tab"
          aria-selected={statusTab === tab}
          onClick={() => {
            setStatusTab(tab);
            setPage(0);
          }}
          className={`relative min-h-11 px-3.5 py-2.5 text-sm transition-colors sm:px-4 ${
            statusTab === tab ? "font-semibold text-forest-deep" : "font-medium text-muted hover:text-forest"
          }`}
        >
          {tab}
          {statusTab === tab ? (
            <motion.span
              layoutId="bookings-status-underline"
              aria-hidden="true"
              className="absolute inset-x-3 -bottom-px h-0.5 bg-forest"
              transition={{ duration: reduce ? 0 : 0.25, ease: MOTION_EASE }}
            />
          ) : null}
        </button>
      ))}
    </div>
  );

  if (totalElements === 0) {
    return (
      <div>
        {statusTabs}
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
      </div>
    );
  }

  const outOfRange = bookings.length === 0 && totalElements > 0;
  const countLabel =
    totalElements === 1
      ? "01 journal entry"
      : `${String(totalElements).padStart(2, "0")} journal entries`;

  return (
    <div>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="eyebrow text-terracotta">{countLabel}</p>
          <p className="mt-2 text-sm text-muted">Newest first</p>
        </div>
        <Link href="/tours" className="btn-secondary btn-rect">
          Find another journey
        </Link>
      </div>

      {statusTabs}

      {outOfRange ? (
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

      {totalPages > 1 ? (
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
