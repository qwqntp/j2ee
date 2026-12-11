"use client";
import { isValidOptionalPhone, PHONE_ERROR } from "@/lib/phone";
import { publishFlash } from "@/lib/flash";

import Link from "next/link";
import { Fragment, useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  ApiError,
  createBooking,
  createPayment,
  getBooking,
  listAdminAccounts,
  listAdminBookings,
  listBookingPayments,
  listDepartures,
  type TravelerInput,
} from "@/lib/api";
import { useAdminAccess } from "@/components/admin-gate";
import { buildAdminBookingInput, canCreateBooking, changeOperationalBookingStatus } from "@/lib/admin-booking-actions";
import { AdminEmptyState, AdminFormActions, AdminFormSection, AdminListPanel, AdminPageHeading, AdminStatusBadge, AdminTableRegion } from "@/components/admin/admin-ui";
import { AdminFormDialog } from "@/components/admin/admin-form-dialog";
import { AdminConfirmDialog } from "@/components/admin/admin-confirm-dialog";
import { AdminTableSkeleton } from "@/components/admin/admin-skeletons";
import { AdminIcon } from "@/components/admin/admin-icons";
import { adminActionStyles } from "@/components/admin/admin-action-styles";
import { statusLabel } from "@/lib/bookings";
import {
  buildBookingListQuery,
  createDebouncedCommit,
  createKeyedRequestTracker,
  type BookingListFilters,
} from "@/lib/booking-list";
import { formatDate, formatDateRange, formatPrice } from "@/lib/format";
import { useAdminQueryState } from "@/lib/use-admin-query-state";
import { useAdminPrivateSearch } from "@/lib/use-admin-private-search";
import { updateAdminQuery } from "@/lib/admin-query-state";
import type { AdminAccount, AdminBookingListItem, AdminListSort, Booking, Payment, TourDeparture } from "@/lib/types";

const DEFAULT_SIZE = 10;
const PAGE_SIZES = [10, 20, 50];
const STATUSES: Array<NonNullable<BookingListFilters["status"]>> = [
  "PENDING",
  "PAID",
  "CONFIRMED",
  "COMPLETED",
  "CANCELLED",
];
const SORTS: Array<{ value: AdminListSort; label: string }> = [
  { value: "createdAt,desc", label: "Newest first" },
  { value: "createdAt,asc", label: "Oldest first" },
  { value: "totalAmount,desc", label: "Total: high to low" },
  { value: "totalAmount,asc", label: "Total: low to high" },
];
const QUERY_SCHEMA = {
  page: { kind: "page" }, size: { kind: "number", allowed: [10, 20, 50], defaultValue: 10 },
  status: { kind: "enum", allowed: ["PENDING", "PAID", "CONFIRMED", "COMPLETED", "CANCELLED"] },
  from: { kind: "date" }, to: { kind: "date" },
  sort: { kind: "enum", allowed: ["createdAt", "totalAmount"], defaultValue: "createdAt" },
  direction: { kind: "enum", allowed: ["asc", "desc"], defaultValue: "desc" },
  q: { kind: "enum", allowed: [] },
} as const;

type FilterForm = {
  status: BookingListFilters["status"];
  from: string;
  to: string;
  q: string;
  sort: AdminListSort;
};

type CommittedQuery = {
  page: number;
  size: number;
  filters: BookingListFilters;
};

const EMPTY_FORM: FilterForm = { status: "", from: "", to: "", q: "", sort: "createdAt,desc" };

export type AdminBookingActionKind = "CASH" | "CONFIRMED" | "COMPLETED" | "CANCELLED";

export function adminBookingActionConfirmation(
  booking: Pick<AdminBookingListItem, "bookingCode" | "totalAmount">,
  kind: AdminBookingActionKind,
): { title: string; consequence: string; confirmLabel: string; destructive: boolean } {
  switch (kind) {
    // createPayment accepts no amount or reference; the server records the booking total.
    case "CASH":
      return { title: "Record cash payment?", consequence: `Record a cash payment of ${formatPrice(booking.totalAmount)} for booking ${booking.bookingCode}. This marks the booking as paid.`, confirmLabel: "Record cash", destructive: false };
    case "CONFIRMED":
      return { title: "Confirm booking?", consequence: `Booking ${booking.bookingCode} will be confirmed.`, confirmLabel: "Confirm booking", destructive: false };
    case "COMPLETED":
      return { title: "Complete booking?", consequence: `Booking ${booking.bookingCode} will be marked as completed.`, confirmLabel: "Complete booking", destructive: false };
    case "CANCELLED":
      return { title: "Cancel booking?", consequence: `Booking ${booking.bookingCode} will be cancelled. This cannot be undone.`, confirmLabel: "Cancel booking", destructive: true };
  }
}

function toFilters(form: FilterForm): BookingListFilters {
  return {
    status: form.status || undefined,
    from: form.from || undefined,
    to: form.to || undefined,
    q: form.q.trim() || undefined,
    sort: form.sort,
  };
}

export function AdminBookings() {
  const { getSession, account } = useAdminAccess();
  const { params, update } = useAdminQueryState(QUERY_SCHEMA);
  const queryString = params.toString();
  const [privateQuery, setPrivateQuery] = useAdminPrivateSearch(account.id, "bookings");
  const query = useMemo<CommittedQuery>(() => {
    const values = new URLSearchParams(queryString);
    return { page: Number(values.get("page") ?? "1") - 1, size: Number(values.get("size") ?? "10"),
      filters: { status: (values.get("status") ?? "") as BookingListFilters["status"],
        from: values.get("from") ?? undefined, to: values.get("to") ?? undefined,
        q: privateQuery || undefined,
        sort: `${values.get("sort") ?? "createdAt"},${values.get("direction") ?? "desc"}` as AdminListSort } };
  }, [queryString, privateQuery]);
  const sourceForm: FilterForm = { status: query.filters.status ?? "", from: query.filters.from ?? "",
    to: query.filters.to ?? "", q: query.filters.q ?? "", sort: query.filters.sort ?? "createdAt,desc" };
  const formKey = JSON.stringify([queryString, sourceForm]);
  const [draft, setDraft] = useState<{ key: string; value: FilterForm } | null>(null);
  const [previousNavigation, setPreviousNavigation] = useState(queryString);
  if (previousNavigation !== queryString) {
    setPreviousNavigation(queryString);
    setDraft(null);
  }
  const form = draft?.key === formKey ? draft.value : sourceForm;
  const waitingForUrl = useRef<string | null>(null);
  const listRequest = useRef<AbortController | null>(null);
  const [bookings, setBookings] = useState<AdminBookingListItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [hasNext, setHasNext] = useState(false);
  const [expandedId, setExpandedId] = useState<number | null>(null);
  const [details, setDetails] = useState<Record<number, Booking>>({});
  const detailCache = useRef<Record<number, Booking>>({});
  const [detailLoadingId, setDetailLoadingId] = useState<number | null>(null);
  const [detailError, setDetailError] = useState<Record<number, string>>({});
  const [detailReloadKey, setDetailReloadKey] = useState(0);
  const detailTracker = useRef(createKeyedRequestTracker());
  const [payments, setPayments] = useState<Record<number, Payment[]>>({});
  const [paymentsLoadingId, setPaymentsLoadingId] = useState<number | null>(null);
  const [paymentsError, setPaymentsError] = useState<Record<number, string>>({});
  const [loading, setLoading] = useState(true);
  const [loaded, setLoaded] = useState(false);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [pendingAction, setPendingAction] = useState<{ booking: AdminBookingListItem; kind: AdminBookingActionKind } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [creating, setCreating] = useState(false);
  const [createForm, setCreateForm] = useState({
    departureId: "", guestCount: "1", accountId: "", note: "",
    travelers: [{ fullName: "", phone: "" }] as TravelerInput[],
  });
  const [accounts, setAccounts] = useState<AdminAccount[]>([]);
  const [departures, setDepartures] = useState<TourDeparture[]>([]);
  const [createBusy, setCreateBusy] = useState(false);
  const [phoneTouched, setPhoneTouched] = useState<Record<number, boolean>>({});
  const [phonesSubmitted, setPhonesSubmitted] = useState(false);

  async function openCreate() {
    setPhoneTouched({});
    setPhonesSubmitted(false);
    setCreateForm({ departureId: "", guestCount: "1", accountId: "", note: "",
      travelers: [{ fullName: "", phone: "" }] });
    setCreating(true);
    try {
      const session = await getSession();
      if (!session) return;
      const [accountPage, departurePage] = await Promise.all([
        listAdminAccounts(session.accessToken, 0, 100),
        listDepartures(session.accessToken, 0, 100),
      ]);
      setAccounts(accountPage.content);
      setDepartures(departurePage.content);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Could not load booking options.");
    }
  }

  async function submitCreate(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setPhonesSubmitted(true);
    if (createForm.travelers.some((traveler) => !isValidOptionalPhone(traveler.phone))) return;
    setCreateBusy(true);
    setError(null);
    try {
      const session = await getSession();
      if (!session || !createForm.accountId) return;
      const travelers = createForm.travelers.map((traveler) => ({
        fullName: traveler.fullName.trim(),
        ...(traveler.phone?.trim() ? { phone: traveler.phone.trim() } : {}),
      }));
      if (travelers.length !== Number(createForm.guestCount) || travelers.some((t) => !t.fullName)) {
        setError("Enter a full name for every guest.");
        return;
      }
      const created = await createBooking(session.accessToken, buildAdminBookingInput(
        Number(createForm.departureId), Number(createForm.guestCount), Number(createForm.accountId),
        createForm.note.trim() || undefined, travelers,
      ));
      publishFlash(`Booking ${created.bookingCode} created.`);
      setCreating(false);
      setReloadKey((key) => key + 1);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Could not create the booking.");
    } finally {
      setCreateBusy(false);
    }
  }

  const commitFilters = useCallback((nextForm: FilterForm, nextSize?: number, mode: "push" | "replace" = "push") => {
    const filters = toFilters(nextForm);
    try {
      buildBookingListQuery({ page: 0, size: nextSize ?? DEFAULT_SIZE, ...filters });
    } catch (err) {
      setError(err instanceof Error ? err.message : "Invalid filters");
      return;
    }
    setError(null);
    const [sort, direction] = nextForm.sort.split(",");
    const patch = { page: null, q: null, size: String(nextSize ?? query.size),
      status: filters.status ?? null, from: filters.from ?? null, to: filters.to ?? null, sort, direction };
    const target = updateAdminQuery(new URLSearchParams(queryString), QUERY_SCHEMA, patch).toString();
    waitingForUrl.current = target === queryString ? null : target;
    if (target !== queryString || nextForm.q.trim() !== privateQuery) listRequest.current?.abort();
    setPrivateQuery(nextForm.q.trim());
    setDraft(null);
    update(patch, mode);
    setExpandedId(null);
  }, [privateQuery, query.size, queryString, setPrivateQuery, update]);

  const debouncedSearch = useMemo(() =>
    createDebouncedCommit<FilterForm>((next) => commitFilters(next, undefined, "replace")),
  [commitFilters]);
  useEffect(() => () => debouncedSearch.cancel(), [debouncedSearch]);
  useEffect(() => () => debouncedSearch.cancel(), [debouncedSearch, queryString]);

  useEffect(() => {
    if (privateQuery === null || (waitingForUrl.current !== null && waitingForUrl.current !== queryString)) return;
    waitingForUrl.current = null;
    const controller = new AbortController();
    listRequest.current = controller;
    let active = true;

    async function load() {
      setLoading(true);
      try {
        const session = await getSession();
        if (!active || !session) return;
        const result = await listAdminBookings(
          session.accessToken,
          query.page,
          query.size,
          query.filters,
          controller.signal,
        );
        if (!active) return;
        setBookings(result.content);
        setTotalElements(result.totalElements);
        setTotalPages(result.totalPages);
        setHasNext(result.hasNext);
        setError(null);
      } catch (err) {
        if (!active || controller.signal.aborted) return;
        setError(
          err instanceof ApiError ? err.message : "Could not load bookings. Try again.",
        );
      } finally {
        if (active) {
          setLoading(false);
          setLoaded(true);
        }
      }
    }

    void load();
    return () => {
      active = false;
      controller.abort();
      if (listRequest.current === controller) listRequest.current = null;
    };
  }, [query, reloadKey, getSession, privateQuery, queryString]);

  useEffect(() => {
    if (expandedId === null || detailCache.current[expandedId]) return;
    const bookingId = expandedId;
    const controller = new AbortController();
    const tracker = detailTracker.current;
    const token = tracker.begin(bookingId);
    let active = true;

    async function loadDetail() {
      setDetailLoadingId(bookingId);
      setDetailError((current) => {
        if (!(bookingId in current)) return current;
        const next = { ...current };
        delete next[bookingId];
        return next;
      });
      try {
        const session = await getSession();
        if (!active || !session || !tracker.isCurrent(bookingId, token)) return;
        const result = await getBooking(session.accessToken, bookingId, controller.signal);
        if (!active || !tracker.isCurrent(bookingId, token)) return;
        detailCache.current = { ...detailCache.current, [bookingId]: result };
        setDetails((current) => ({ ...current, [bookingId]: result }));
      } catch (err) {
        if (!active || controller.signal.aborted || !tracker.isCurrent(bookingId, token)) return;
        setDetailError((current) => ({
          ...current,
          [bookingId]:
            err instanceof ApiError ? err.message : "Could not load booking details. Try again.",
        }));
      } finally {
        if (active) {
          setDetailLoadingId((current) => (current === bookingId ? null : current));
        }
      }
    }

    void loadDetail();
    return () => {
      active = false;
      tracker.cancel(bookingId);
      controller.abort();
      setDetailLoadingId((current) => (current === bookingId ? null : current));
    };
  }, [expandedId, detailReloadKey, getSession]);

  function updateForm(patch: Partial<FilterForm>, debounce = false) {
    const next = { ...form, ...patch };
    setDraft({ key: formKey, value: next });
    if (debounce) {
      debouncedSearch.schedule(next);
    } else {
      debouncedSearch.cancel();
      commitFilters(next);
    }
  }

  function clearFilters() {
    debouncedSearch.cancel();
    setDraft(null);
    commitFilters(EMPTY_FORM);
  }

  function changeSize(nextSize: number) {
    debouncedSearch.cancel();
    commitFilters(form, nextSize);
  }

  function retryDetail(bookingId: number) {
    setDetailError((current) => {
      if (!(bookingId in current)) return current;
      const next = { ...current };
      delete next[bookingId];
      return next;
    });
    setDetailReloadKey((key) => key + 1);
  }

  async function loadPayments(bookingId: number) {
    if (payments[bookingId]) return;
    setPaymentsLoadingId(bookingId);
    setPaymentsError((current) => {
      const next = { ...current };
      delete next[bookingId];
      return next;
    });
    try {
      const session = await getSession();
      if (!session) return;
      const result = await listBookingPayments(session.accessToken, bookingId);
      setPayments((current) => ({ ...current, [bookingId]: result }));
    } catch (err) {
      setPaymentsError((current) => ({
        ...current,
        [bookingId]:
          err instanceof ApiError ? err.message : "Could not load payments. Try again.",
      }));
    } finally {
      setPaymentsLoadingId(null);
    }
  }

  function invalidatePayments(bookingId: number) {
    setPayments((current) => {
      const next = { ...current };
      delete next[bookingId];
      return next;
    });
    setPaymentsError((current) => {
      const next = { ...current };
      delete next[bookingId];
      return next;
    });
  }

  function invalidateDetail(bookingId: number) {
    if (bookingId in detailCache.current) {
      const next = { ...detailCache.current };
      delete next[bookingId];
      detailCache.current = next;
      setDetails(next);
    }
    setDetailError((current) => {
      if (!(bookingId in current)) return current;
      const next = { ...current };
      delete next[bookingId];
      return next;
    });
    setDetailReloadKey((key) => key + 1);
  }

  async function run(
    booking: AdminBookingListItem,
    action: (token: string) => Promise<unknown>,
    message: string,
  ) {
    setBusyId(booking.id);
    setError(null);
    try {
      const session = await getSession();
      if (!session) return;
      await action(session.accessToken);
      invalidatePayments(booking.id);
      invalidateDetail(booking.id);
      publishFlash(message);
      setReloadKey((key) => key + 1);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "The action failed. Try again.");
    } finally {
      setBusyId(null);
    }
  }

  function runConfirmedAction(pending: { booking: AdminBookingListItem; kind: AdminBookingActionKind }) {
    const { booking, kind } = pending;
    if (kind === "CASH") {
      return run(booking,
        (token) => createPayment(token, { bookingId: booking.id, paymentMethod: "CASH", status: "SUCCESS" }),
        `Cash payment recorded for ${booking.bookingCode}.`);
    }
    const outcome = kind === "CONFIRMED" ? "confirmed" : kind === "COMPLETED" ? "completed" : "cancelled";
    return run(booking,
      (token) => changeOperationalBookingStatus(token, booking.id, kind, account.roleName),
      `${booking.bookingCode} ${outcome}.`);
  }

  if (!loaded) {
    return <AdminTableSkeleton label="Loading bookings…" filters={5} pagination />;
  }

  const pendingConfirmation = pendingAction
    ? adminBookingActionConfirmation(pendingAction.booking, pendingAction.kind)
    : null;

  return (
    <div>
      <AdminPageHeading title="Bookings & payments"
        description="Monitor reservations, review payment history, and manage booking status."
        action={canCreateBooking(account.roleName) ? <button type="button" onClick={() => void openCreate()} className="btn-primary min-h-0 px-4 py-2 text-xs">New booking</button> : undefined} />

      <AdminFormDialog open={creating} title="Create booking for a customer" busy={createBusy}
        onDismiss={() => { setCreating(false); setError(null); }}>
        <form onSubmit={submitCreate}>
          <AdminFormSection title="Booking details">
            <div className="space-y-4">
              <div>
                <label htmlFor="admin-booking-departure" className="label">Departure</label>
                <select id="admin-booking-departure" required className="field"
                  value={createForm.departureId}
                  onChange={(event) => setCreateForm({ ...createForm, departureId: event.target.value })}>
                  <option value="">Choose a departure</option>
                  {departures.map((departure) => (
                    <option key={departure.id} value={departure.id}>
                      Tour {departure.tourId} · {formatDateRange(departure.startDate, departure.endDate)}
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label htmlFor="admin-booking-account" className="label">Customer account</label>
                <select id="admin-booking-account" required className="field"
                  value={createForm.accountId}
                  onChange={(event) => setCreateForm({ ...createForm, accountId: event.target.value })}>
                  <option value="">Choose an account</option>
                  {accounts.map((account) => (
                    <option key={account.id} value={account.id}>{account.username}</option>
                  ))}
                </select>
              </div>
              <div>
                <label htmlFor="admin-booking-guests" className="label">Guests</label>
                <input id="admin-booking-guests" type="number" min={1} required className="field"
                  value={createForm.guestCount}
                  onChange={(event) => {
                    const count = Math.max(1, Number(event.target.value) || 1);
                    setCreateForm((current) => ({
                      ...current,
                      guestCount: String(count),
                      travelers: Array.from({ length: count },
                        (_, index) => current.travelers[index] ?? { fullName: "", phone: "" }),
                    }));
                  }} />
              </div>
              <div>
                <label htmlFor="admin-booking-note" className="label">Note (optional)</label>
                <textarea id="admin-booking-note" rows={2} className="field" value={createForm.note}
                  onChange={(event) => setCreateForm({ ...createForm, note: event.target.value })} />
              </div>
            </div>
          </AdminFormSection>
          <AdminFormSection title="Travelers"
            description="One full name per guest; these rows appear in the departure passenger list.">
            <div className="space-y-3">
              {createForm.travelers.map((traveler, index) => (
                <div key={index} className="grid gap-3 sm:grid-cols-2">
                  <div>
                    <label htmlFor={`admin-traveler-name-${index}`} className="label">
                      Traveler {index + 1} full name
                    </label>
                    <input id={`admin-traveler-name-${index}`} required maxLength={255} className="field"
                      value={traveler.fullName}
                      onChange={(event) => setCreateForm((current) => ({
                        ...current,
                        travelers: current.travelers.map((row, rowIndex) =>
                          rowIndex === index ? { ...row, fullName: event.target.value } : row),
                      }))} />
                  </div>
                  <div>
                    <label htmlFor={`admin-traveler-phone-${index}`} className="label">
                      Phone (optional)
                    </label>
                    <input id={`admin-traveler-phone-${index}`} type="tel" inputMode="tel" autoComplete="tel" maxLength={20} className="field"
                      value={traveler.phone ?? ""}
                      onBlur={() => setPhoneTouched((current) => ({ ...current, [index]: true }))}
                      aria-invalid={(phonesSubmitted || phoneTouched[index]) && !isValidOptionalPhone(traveler.phone)}
                      aria-describedby={(phonesSubmitted || phoneTouched[index]) && !isValidOptionalPhone(traveler.phone) ? `admin-traveler-phone-error-${index}` : undefined}
                      onChange={(event) => setCreateForm((current) => ({
                        ...current,
                        travelers: current.travelers.map((row, rowIndex) =>
                          rowIndex === index ? { ...row, phone: event.target.value } : row),
                      }))} />
                    {(phonesSubmitted || phoneTouched[index]) && !isValidOptionalPhone(traveler.phone) && <p id={`admin-traveler-phone-error-${index}`} className="mt-1 text-sm text-red-700">{PHONE_ERROR}</p>}
                  </div>
                </div>
              ))}
            </div>
          </AdminFormSection>
          <AdminFormActions>
            <button type="submit" disabled={createBusy} className="btn-primary">Create booking</button>
            <button type="button" className="btn-secondary" onClick={() => setCreating(false)}>Cancel</button>
          </AdminFormActions>
        </form>
      </AdminFormDialog>

      <AdminListPanel busy={loading}>
      <form
        aria-label="Filter bookings"
        onSubmit={(event) => {
          event.preventDefault();
          debouncedSearch.cancel();
          commitFilters(form);
        }}
        className="admin-filter-bar admin-toolbar"
      >
        <label className="admin-toolbar-search">
          <span className="sr-only">Search bookings</span><AdminIcon name="search" className="size-4" />
          <input id="booking-q" type="search" maxLength={100} placeholder="Code, account, tour" className="field"
            value={form.q} onChange={(event) => updateForm({ q: event.target.value }, true)} />
        </label>
        <div className="admin-toolbar-row">
          <div className="admin-toolbar-control">
            <label htmlFor="booking-status" className="label">
              Status
            </label>
            <select
              id="booking-status"
              className="field"
              value={form.status}
              onChange={(event) =>
                updateForm({
                  status: event.target.value as BookingListFilters["status"],
                })
              }
            >
              <option value="">All statuses</option>
              {STATUSES.map((status) => (
                <option key={status} value={status}>
                  {statusLabel(status)}
                </option>
              ))}
            </select>
          </div>
          <div className="admin-toolbar-dates">
          <div className="admin-toolbar-control">
            <label htmlFor="booking-from" className="label">
              From
            </label>
            <input
              id="booking-from"
              type="date"
              className="field"
              value={form.from}
              onChange={(event) => updateForm({ from: event.target.value })}
            />
          </div>
          <div className="admin-toolbar-control">
            <label htmlFor="booking-to" className="label">
              To
            </label>
            <input
              id="booking-to"
              type="date"
              className="field"
              value={form.to}
              onChange={(event) => updateForm({ to: event.target.value })}
            />
          </div>
          </div>
          <div className="admin-toolbar-control">
            <label htmlFor="booking-sort" className="label">
              Sort
            </label>
            <select
              id="booking-sort"
              className="field"
              value={form.sort}
              onChange={(event) => updateForm({ sort: event.target.value as AdminListSort })}
            >
              {SORTS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </div>
          <div className="admin-toolbar-control">
            <label htmlFor="booking-size" className="label">
              Per page
            </label>
            <select
              id="booking-size"
              className="field"
              value={query.size}
              onChange={(event) => changeSize(Number(event.target.value))}
            >
              {PAGE_SIZES.map((option) => (
                <option key={option} value={option}>
                  {option}
                </option>
              ))}
            </select>
          </div>
          <button type="button" onClick={clearFilters} className="admin-toolbar-ghost">
            Clear
          </button>
        </div>
      </form>

      {error ? (
        <div role="alert" className="admin-notice mt-5">
          <p>{error}</p>
          <button
            type="button"
            onClick={() => setReloadKey((key) => key + 1)}
            className="btn-secondary mt-3 min-h-0 px-4 py-2 text-xs"
          >
            Try again
          </button>
        </div>
      ) : null}

      {bookings.length === 0 ? (
        !error && <AdminEmptyState title="No bookings found" description="Try clearing the filters to see other bookings." />
      ) : (
        <AdminTableRegion label="Bookings">
          <table className="w-full min-w-[56rem] text-left text-sm">
            <thead className="border-b border-line bg-sage/10 text-[11px] uppercase tracking-[0.12em] text-muted">
              <tr>
                <th className="px-4 py-3 font-semibold">Code</th>
                <th className="px-4 py-3 font-semibold">Tour</th>
                <th className="px-4 py-3 font-semibold">Dates</th>
                <th className="px-4 py-3 font-semibold">Guests</th>
                <th className="px-4 py-3 font-semibold">Total</th>
                <th className="px-4 py-3 font-semibold">Status</th>
                <th className="px-4 py-3 font-semibold">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {bookings.map((booking) => {
                const busy = busyId === booking.id;
                const expanded = expandedId === booking.id;
                const detail = details[booking.id];
                return (
                  <Fragment key={booking.id}>
                    <tr className="align-top">
                      <td className="px-4 py-4 font-medium text-charcoal">
                        {booking.bookingCode}
                      </td>
                      <td className="px-4 py-4 text-muted">
                        {booking.tourName ?? "—"}
                      </td>
                      <td className="px-4 py-4 text-muted">
                        {formatDateRange(booking.startDate, booking.endDate)}
                      </td>
                      <td className="px-4 py-4 text-muted">{booking.guestCount}</td>
                      <td className="px-4 py-4 text-charcoal">
                        {formatPrice(booking.totalAmount)}
                      </td>
                      <td className="px-4 py-4">
                        <AdminStatusBadge tone={booking.status === "CANCELLED" ? "danger" :
                          booking.status === "PENDING" ? "warning" :
                          booking.status === "PAID" || booking.status === "COMPLETED" ? "positive" : "neutral"}>
                          {statusLabel(booking.status)}
                        </AdminStatusBadge>
                      </td>
                      <td className="px-4 py-4">
                        <div className="flex flex-wrap gap-2">
                          <button
                            type="button"
                            aria-expanded={expanded}
                            aria-label={`${expanded ? "Hide" : "View"} details for booking ${booking.bookingCode}`}
                            title={expanded ? "Hide details" : "View details"}
                            onClick={() =>
                              setExpandedId((current) => (current === booking.id ? null : booking.id))
                            }
                            className={adminActionStyles.view}
                          >
                            <AdminIcon name="eye" className="size-4" />
                          </button>
                          {booking.status === "PENDING" ? (
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => setPendingAction({ booking, kind: "CASH" })}
                              className="admin-row-action"
                            >
                              Record cash
                            </button>
                          ) : null}
                          {booking.status === "PAID" ? (
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => setPendingAction({ booking, kind: "CONFIRMED" })}
                              className="admin-row-action"
                            >
                              Confirm
                            </button>
                          ) : null}
                          {booking.status === "CONFIRMED" ? (
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => setPendingAction({ booking, kind: "COMPLETED" })}
                              className="admin-row-action"
                            >
                              Complete
                            </button>
                          ) : null}
                          {booking.status === "PENDING" ? (
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => setPendingAction({ booking, kind: "CANCELLED" })}
                              className="admin-danger-action"
                            >
                              Cancel
                            </button>
                          ) : null}
                          {busy ? <span className="text-xs text-muted">Working…</span> : null}
                        </div>
                      </td>
                    </tr>
                    {expanded ? (
                      <tr>
                        <td colSpan={7} className="bg-sage/5 px-6 py-5">
                          {detail ? (
                            <div className="grid gap-6 lg:grid-cols-2">
                              <section>
                                <p className="eyebrow text-forest">Booking note</p>
                                <p className="mt-2 text-sm text-charcoal">
                                  {detail.note || "No note."}
                                </p>
                                {detail.promotion ? (
                                  <p className="mt-3 text-sm text-muted">
                                    Promotion:{" "}
                                    <span className="text-charcoal">
                                      {detail.promotion.name} ({detail.promotion.code})
                                    </span>
                                  </p>
                                ) : null}
                                <Link
                                  href={`/admin/invoices/${booking.id}`}
                                  className="btn-secondary mt-4 min-h-0 px-4 py-2 text-xs"
                                >
                                  View invoice
                                </Link>
                              </section>
                              <section>
                                <p className="eyebrow text-forest">Travelers</p>
                                {detail.travelers.length === 0 ? (
                                  <p className="mt-2 text-sm text-muted">No travelers recorded.</p>
                                ) : (
                                  <table className="mt-2 w-full text-left text-xs">
                                    <thead className="text-muted">
                                      <tr>
                                        <th className="py-2 pr-3 font-semibold">Name</th>
                                        <th className="py-2 pr-3 font-semibold">DOB</th>
                                        <th className="py-2 pr-3 font-semibold">Email</th>
                                        <th className="py-2 font-semibold">Phone</th>
                                      </tr>
                                    </thead>
                                    <tbody className="divide-y divide-line">
                                      {detail.travelers.map((traveler) => (
                                        <tr key={traveler.id} className="text-charcoal">
                                          <td className="py-2 pr-3">{traveler.name}</td>
                                          <td className="py-2 pr-3">
                                            {traveler.dateOfBirth
                                              ? formatDate(traveler.dateOfBirth)
                                              : "—"}
                                          </td>
                                          <td className="py-2 pr-3">{traveler.email ?? "—"}</td>
                                          <td className="py-2">{traveler.phone ?? "—"}</td>
                                        </tr>
                                      ))}
                                    </tbody>
                                  </table>
                                )}
                              </section>
                            </div>
                          ) : detailError[booking.id] ? (
                            <div role="alert" className="text-sm text-terracotta">
                              <p>{detailError[booking.id]}</p>
                              <button
                                type="button"
                                onClick={() => retryDetail(booking.id)}
                                className="admin-row-action mt-2"
                              >
                                Retry
                              </button>
                            </div>
                          ) : (
                            <p role="status" className="text-sm text-muted">
                              {detailLoadingId === booking.id ? "Loading details…" : "Loading details…"}
                            </p>
                          )}

                          <div className="mt-6">
                            <div className="flex flex-wrap items-center gap-3">
                              <p className="eyebrow text-forest">Payment history</p>
                              <button
                                type="button"
                                disabled={paymentsLoadingId === booking.id}
                                onClick={() => loadPayments(booking.id)}
                                className="admin-row-action"
                              >
                                {paymentsLoadingId === booking.id ? "Loading…" : "Load payments"}
                              </button>
                            </div>
                            {paymentsError[booking.id] ? (
                              <p role="alert" className="mt-2 text-sm text-terracotta">
                                {paymentsError[booking.id]}
                              </p>
                            ) : null}
                            {payments[booking.id] ? (
                              payments[booking.id].length === 0 ? (
                                <p className="mt-2 text-sm text-muted">No payments recorded.</p>
                              ) : (
                                <table className="mt-3 w-full text-left text-xs">
                                  <thead className="text-muted">
                                    <tr>
                                      <th className="py-2 pr-3 font-semibold">Amount</th>
                                      <th className="py-2 pr-3 font-semibold">Method</th>
                                      <th className="py-2 pr-3 font-semibold">Status</th>
                                      <th className="py-2 pr-3 font-semibold">Paid at</th>
                                      <th className="py-2 font-semibold">Created at</th>
                                    </tr>
                                  </thead>
                                  <tbody className="divide-y divide-line">
                                    {payments[booking.id].map((payment) => (
                                      <tr key={payment.id} className="text-charcoal">
                                        <td className="py-2 pr-3">
                                          {formatPrice(payment.amount)}
                                        </td>
                                        <td className="py-2 pr-3">{payment.paymentMethod}</td>
                                        <td className="py-2 pr-3">{payment.status}</td>
                                        <td className="py-2 pr-3">
                                          {payment.paidAt ? formatDate(payment.paidAt) : "—"}
                                        </td>
                                        <td className="py-2">{formatDate(payment.createdAt)}</td>
                                      </tr>
                                    ))}
                                  </tbody>
                                </table>
                              )
                            ) : null}
                          </div>
                        </td>
                      </tr>
                    ) : null}
                  </Fragment>
                );
              })}
            </tbody>
          </table>
        </AdminTableRegion>
      )}

      <div className="admin-pagination mt-5">
        <button
          type="button"
          disabled={query.page === 0 || loading}
          onClick={() => update({ page: String(query.page) })}
          className="btn-secondary min-h-0 px-4 py-2 text-xs disabled:opacity-50"
        >
          Previous
        </button>
        <div className="text-center text-sm text-muted">
          <p>
            Page {query.page + 1} of {Math.max(totalPages, 1)}
          </p>
          <p>{totalElements} bookings</p>
        </div>
        <button
          type="button"
          disabled={!hasNext || loading}
          onClick={() => update({ page: String(query.page + 2) })}
          className="btn-secondary min-h-0 px-4 py-2 text-xs disabled:opacity-50"
        >
          Next
        </button>
      </div>
      </AdminListPanel>
      {pendingAction && pendingConfirmation ? (
        <AdminConfirmDialog
          title={pendingConfirmation.title}
          target={pendingAction.booking.bookingCode}
          consequence={pendingConfirmation.consequence}
          confirmLabel={pendingConfirmation.confirmLabel}
          destructive={pendingConfirmation.destructive}
          onDismiss={() => setPendingAction(null)}
          onConfirm={() => { if (pendingAction) void runConfirmedAction(pendingAction); }}
        />
      ) : null}
    </div>
  );
}
