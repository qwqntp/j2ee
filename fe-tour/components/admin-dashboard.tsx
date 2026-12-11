"use client";

import { useEffect, useState } from "react";
import { buildDashboardCards, datePresetRange, shouldShowSignIn } from "@/lib/admin-stats";
import { ApiError, getAdminStats, getRevenueByTourCsv, getRevenueCsv } from "@/lib/api";
import { useAdminAccess } from "@/components/admin-gate";
import { AdminPageHeading, AdminTableRegion } from "@/components/admin/admin-ui";
import { AdminBarPanel, AdminStatCard } from "@/components/admin/admin-dashboard-panels";
import { AdminDashboardSkeleton } from "@/components/admin/admin-skeletons";
import { statusLabel } from "@/lib/bookings";
import { formatDate, formatPrice, seatsLabel } from "@/lib/format";
import type { AdminStats } from "@/lib/types";

const BOOKING_STATUSES = ["PENDING", "PAID", "CONFIRMED", "COMPLETED", "CANCELLED"] as const;

function downloadCsv(csv: string, filename: string) {
  const url = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function AdminDashboard() {
  const { getSession } = useAdminAccess();
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [exporting, setExporting] = useState(false);
  const rangeError = Boolean(from) !== Boolean(to)
    ? "Choose both a from date and a to date to filter stats."
    : from && to && from > to
      ? "From date must be on or before the to date."
      : null;
  const rangeInvalid = rangeError !== null;

  useEffect(() => {
    let active = true;

    async function load() {
      if (rangeError) {
        setError(rangeError);
        setLoading(false);
        return;
      }
      setLoading(true);
      try {
        const session = await getSession();
        if (!active || !session) return;
        const result = await getAdminStats(session.accessToken, from || undefined, to || undefined);
        if (!active) return;
        setStats(result);
        setError(null);
      } catch (err) {
        if (!active) return;
        setError(
          err instanceof ApiError ? err.message : "Could not load dashboard stats. Try again.",
        );
      } finally {
        if (active) setLoading(false);
      }
    }

    void load();
    return () => {
      active = false;
    };
  }, [reloadKey, from, to, getSession, rangeError]);

  async function exportCsv() {
    if (rangeError || !from || !to) {
      setError(rangeError ?? "Choose both a from date and a to date.");
      return;
    }
    setExporting(true);
    setError(null);
    try {
      const session = await getSession();
      if (!session) return;
      const csv = await getRevenueCsv(session.accessToken, from, to);
      downloadCsv(csv, "revenue.csv");
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Could not export the revenue report.");
    } finally {
      setExporting(false);
    }
  }

  async function exportByTourCsv() {
    if (rangeError || !from || !to) {
      setError(rangeError ?? "Choose both a from date and a to date.");
      return;
    }
    setExporting(true);
    setError(null);
    try {
      const session = await getSession();
      if (!session) return;
      const csv = await getRevenueByTourCsv(session.accessToken, from, to);
      downloadCsv(csv, "revenue-by-tour.csv");
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Could not export the per-tour report.");
    } finally {
      setExporting(false);
    }
  }

  function applyPreset(days: number) {
    const range = datePresetRange(days);
    setFrom(range.from);
    setTo(range.to);
  }

  const errorPanel = error ? (
    <div
      role="alert"
      className="admin-notice mt-5"
    >
      <p className="text-sm text-terracotta">{error}</p>
      <button
        type="button"
        onClick={() => setReloadKey((key) => key + 1)}
        className="btn-secondary mt-3 min-h-0 px-4 py-2 text-xs"
      >
        Retry
      </button>
    </div>
  ) : null;

  if (loading && !stats) {
    return <AdminDashboardSkeleton />;
  }

  if (shouldShowSignIn(stats, error)) {
    return (
      <div className="admin-notice">
        Sign in to view dashboard statistics.
      </div>
    );
  }

  if (!stats) {
    return errorPanel;
  }

  const { primary, secondary } = buildDashboardCards(stats);

  return (
    <div>
      <AdminPageHeading title="Operations overview"
        description="Track successful payments, booking activity, and upcoming tours."
        action={
          <div className="flex flex-wrap items-center gap-2">
            {[7, 30, 90].map((days) => (
              <button key={days} type="button" onClick={() => applyPreset(days)}
                className="btn-secondary min-h-0 px-3 py-1 text-xs">{days} days</button>
            ))}
            <input
              type="date"
              aria-label="Revenue from date"
              value={from}
              onChange={(event) => setFrom(event.target.value)}
              className="field min-h-0 w-auto px-3 py-1 text-xs"
            />
            <input
              type="date"
              aria-label="Revenue to date"
              value={to}
              onChange={(event) => setTo(event.target.value)}
              className="field min-h-0 w-auto px-3 py-1 text-xs"
            />
            <button
              type="button"
              onClick={() => void exportCsv()}
              disabled={exporting}
              className="btn-secondary min-h-0 px-4 py-2 text-xs"
            >
              {exporting ? "Exporting…" : "Export CSV"}
            </button>
            <button
              type="button"
              onClick={() => void exportByTourCsv()}
              disabled={exporting}
              className="btn-secondary min-h-0 px-4 py-2 text-xs"
            >
              By tour CSV
            </button>
            {!rangeInvalid && <p className="admin-page-meta">Data as of {formatDate(stats.generatedAt)}</p>}
          </div>
        }
      />

      {errorPanel}
      {loading && <p role="status" className="admin-refresh">Updating dashboard…</p>}
      {rangeInvalid && (
        <p role="status" className="admin-refresh">Stats are hidden until a valid date range is selected.</p>
      )}

      {!rangeInvalid && (<>
      <dl className="admin-kpi-grid mt-5">
        {primary.map((card) => <AdminStatCard key={card.label} card={card} />)}
      </dl>

      <div className="admin-analytics-grid mt-5">
        <AdminBarPanel title="Tour booking activity" description="Booking counts for the top tours in this report."
          empty="No tour booking activity to show yet."
          rows={stats.topTours.map((tour) => ({ key: tour.tourId, label: tour.tourName, count: tour.bookingCount }))}
        />
        <AdminBarPanel title="Bookings by status" description="Booking counts by current status."
          empty="No booking statuses to show."
          rows={BOOKING_STATUSES.map((status) => ({ key: status, label: statusLabel(status), count: stats.bookingsByStatus[status] }))}
        />
      </div>

      <section className="admin-panel mt-5 px-5 py-4">
        <h2 className="text-lg font-semibold tracking-tight">Performance and capacity</h2>
        <dl className="mt-3 grid gap-x-5 gap-y-3 min-[600px]:grid-cols-3">
          {secondary.map((card) => (
            <div key={card.label} className="border-t border-line/70 pt-3">
              <dt className="text-sm text-muted">{card.label}</dt>
              <dd className="mt-1 font-semibold tabular-nums">{card.value}</dd>
            </div>
          ))}
        </dl>
      </section>

      <div className="admin-analytics-grid mt-5">
        <section className="admin-panel admin-dashboard-table min-w-0">
          <h2 className="px-5 pt-4 text-lg font-semibold tracking-tight">Top tours</h2>
          {stats.topTours.length === 0 ? (
            <p className="admin-notice mt-3">
              No booking performance yet.
            </p>
          ) : (
            <AdminTableRegion label="Top tours" className="mt-3">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-line text-muted">
                  <tr>
                    <th scope="col" className="font-semibold">Tour</th>
                    <th scope="col" className="text-right font-semibold">Bookings</th>
                    <th scope="col" className="text-right font-semibold">Booking value</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {stats.topTours.map((tour) => (
                    <tr key={tour.tourId}>
                      <td className="font-medium text-charcoal">{tour.tourName}</td>
                      <td className="text-right text-muted tabular-nums">{tour.bookingCount}</td>
                      <td className="text-right tabular-nums">{formatPrice(tour.revenue)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </AdminTableRegion>
          )}
        </section>
      <section className="admin-panel admin-dashboard-table min-w-0">
        <h2 className="px-5 pt-4 text-lg font-semibold tracking-tight">Capacity risks</h2>
        {stats.capacityRisks.length === 0 ? (
          <p className="admin-notice mt-3">
            No low-capacity departures in the next 90 days.
          </p>
        ) : (
          <AdminTableRegion label="Capacity risks" className="mt-3">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-line bg-sage/10 text-[11px] uppercase tracking-[0.12em] text-muted">
                <tr>
                  <th className="px-4 py-3 font-semibold">Tour</th>
                  <th className="px-4 py-3 font-semibold">Departure</th>
                  <th className="px-4 py-3 font-semibold">Seats</th>
                  <th className="px-4 py-3 font-semibold">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {stats.capacityRisks.map((risk) => (
                  <tr key={risk.departureId}>
                    <td className="px-4 py-3 font-medium text-charcoal">{risk.tourName}</td>
                    <td className="px-4 py-3 text-muted">{formatDate(risk.startDate)}</td>
                    <td className="px-4 py-3 text-muted">{seatsLabel(risk.remainingSeats)}</td>
                    <td className="px-4 py-3 text-muted">{risk.status}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </AdminTableRegion>
        )}
      </section>
      </div>

      <div className="admin-analytics-grid mt-5">
        <section className="admin-panel admin-dashboard-table min-w-0">
          <h2 className="px-5 pt-4 text-lg font-semibold tracking-tight">Recent bookings</h2>
          {stats.recentBookings.length === 0 ? (
            <p className="admin-notice mt-3">No bookings in this window.</p>
          ) : (
            <AdminTableRegion label="Recent bookings" className="mt-3">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-line text-muted">
                  <tr><th scope="col" className="font-semibold">Booking</th>
                    <th scope="col" className="font-semibold">Created</th>
                    <th scope="col" className="text-right font-semibold">Total</th>
                    <th scope="col" className="font-semibold">Status</th></tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {stats.recentBookings.map((item) => (
                    <tr key={item.id}>
                      <td className="px-4 py-3">{item.label}</td>
                      <td className="px-4 py-3 text-muted">{formatDate(item.createdAt)}</td>
                      <td className="px-4 py-3 text-right tabular-nums">{formatPrice(item.amount)}</td>
                      <td className="px-4 py-3 text-muted">{statusLabel(item.status)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </AdminTableRegion>
          )}
        </section>
        <section className="admin-panel admin-dashboard-table min-w-0">
          <h2 className="px-5 pt-4 text-lg font-semibold tracking-tight">Failed payments</h2>
          {stats.failedPayments.length === 0 ? (
            <p className="admin-notice mt-3">No failed payments in this window.</p>
          ) : (
            <AdminTableRegion label="Failed payments" className="mt-3">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-line text-muted">
                  <tr><th scope="col" className="font-semibold">Payment</th>
                    <th scope="col" className="font-semibold">Created</th>
                    <th scope="col" className="text-right font-semibold">Amount</th>
                    <th scope="col" className="font-semibold">Status</th></tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {stats.failedPayments.map((item) => (
                    <tr key={item.id}>
                      <td className="px-4 py-3">{item.label}</td>
                      <td className="px-4 py-3 text-muted">{formatDate(item.createdAt)}</td>
                      <td className="px-4 py-3 text-right tabular-nums">{formatPrice(item.amount)}</td>
                      <td className="px-4 py-3 text-muted">{statusLabel(item.status)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </AdminTableRegion>
          )}
        </section>
      </div>
      </>)}
    </div>
  );
}
