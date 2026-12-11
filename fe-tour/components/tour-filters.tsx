"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useRef, useState, useTransition } from "react";
import {
  TOUR_SORT_OPTIONS,
  buildTourHref,
  buildTourSortHref,
  hasActiveTourFilters,
  readTourFilters,
  validateTourFilters,
  type TourFilters,
  type TourSort,
} from "@/lib/tour-filters";
import type { TourDestinationOption } from "@/lib/types";
import { IconSearch } from "./icons";

type Props = {
  filters: TourFilters;
  destinations: TourDestinationOption[];
  countLabel?: string;
};

type Field = keyof TourFilters;

/**
 * Chip label for the destination filter. A stale or invalid id (not in the
 * loaded destination list) shows a readable fallback, never the raw id.
 */
export function destinationFilterLabel(destinations: TourDestinationOption[], destinationId: string): string {
  if (!destinationId) return "";
  return destinations.find((d) => String(d.id) === destinationId)?.name ?? "Unknown destination";
}

export function TourFiltersForm({ filters, destinations, countLabel }: Props) {
  const router = useRouter();
  const searchParams = useSearchParams();
  const [draft, setDraft] = useState(filters);
  const [error, setError] = useState<string | null>(null);
  const [pending, startTransition] = useTransition();
  const dialog = useRef<HTMLDialogElement>(null);
  const active = hasActiveTourFilters(filters);

  function change(field: Field, value: string) {
    setDraft((current) => ({ ...current, [field]: value }));
  }

  function apply(event: React.FormEvent) {
    event.preventDefault();
    const next = readTourFilters({ ...draft });
    const message = validateTourFilters(next);
    if (message) {
      setError(message);
      return;
    }
    setError(null);
    dialog.current?.close();
    startTransition(() => router.push(buildTourHref(next)));
  }

  function changeSort(value: TourSort | "") {
    if (value === filters.sort) return;
    change("sort", value);
    startTransition(() => router.push(buildTourSortHref(searchParams.toString(), value), { scroll: false }));
  }

  const groups: { label: string; fields: Field[]; value: string }[] = [
    { label: "Search", fields: ["keyword"], value: filters.keyword },
    { label: "Destination", fields: ["destinationId"], value: destinationFilterLabel(destinations, filters.destinationId) },
    { label: "Min price", fields: ["minPrice"], value: filters.minPrice && `₫${filters.minPrice}` },
    { label: "Max price", fields: ["maxPrice"], value: filters.maxPrice && `₫${filters.maxPrice}` },
    { label: "From", fields: ["startFrom"], value: filters.startFrom },
    { label: "Until", fields: ["startTo"], value: filters.startTo },
    { label: "Min days", fields: ["minDays"], value: filters.minDays },
    { label: "Max days", fields: ["maxDays"], value: filters.maxDays },
  ];

  function fields(prefix: string) {
    return (
      <>
        <details className="catalogue-filter-group" name={`${prefix}-filters`}>
          <summary>Destination</summary>
          <div className="catalogue-filter-popover">
            <label htmlFor={`${prefix}-destination`}>Destination</label>
            <select id={`${prefix}-destination`} value={draft.destinationId} onChange={(e) => change("destinationId", e.target.value)}>
              <option value="">Anywhere</option>
              {destinations.map((destination) => <option key={destination.id} value={destination.id}>{destination.name}</option>)}
            </select>
          </div>
        </details>
        <details className="catalogue-filter-group" name={`${prefix}-filters`}>
          <summary>Budget</summary>
          <div className="catalogue-filter-popover">
            <label htmlFor={`${prefix}-min-price`}>Min price (₫)</label>
            <input id={`${prefix}-min-price`} type="number" min="0" step="any" inputMode="decimal" value={draft.minPrice} onChange={(e) => change("minPrice", e.target.value)} />
            <label htmlFor={`${prefix}-max-price`}>Max price (₫)</label>
            <input id={`${prefix}-max-price`} type="number" min="0" step="any" inputMode="decimal" value={draft.maxPrice} onChange={(e) => change("maxPrice", e.target.value)} />
          </div>
        </details>
        <details className="catalogue-filter-group" name={`${prefix}-filters`}>
          <summary>Duration</summary>
          <div className="catalogue-filter-popover">
            <label htmlFor={`${prefix}-min-days`}>Min days</label>
            <input id={`${prefix}-min-days`} type="number" min="1" step="1" value={draft.minDays} onChange={(e) => change("minDays", e.target.value)} />
            <label htmlFor={`${prefix}-max-days`}>Max days</label>
            <input id={`${prefix}-max-days`} type="number" min="1" step="1" value={draft.maxDays} onChange={(e) => change("maxDays", e.target.value)} />
          </div>
        </details>
        <details className="catalogue-filter-group" name={`${prefix}-filters`}>
          <summary>Departure dates</summary>
          <div className="catalogue-filter-popover">
            <label htmlFor={`${prefix}-from`}>Departing from</label>
            <input id={`${prefix}-from`} type="date" value={draft.startFrom} onChange={(e) => change("startFrom", e.target.value)} />
            <label htmlFor={`${prefix}-to`}>Departing until</label>
            <input id={`${prefix}-to`} type="date" value={draft.startTo} onChange={(e) => change("startTo", e.target.value)} />
          </div>
        </details>
      </>
    );
  }

  return (
    <div className="catalogue-controls">
      <form onSubmit={apply} aria-label="Filter journeys">
        <div className="catalogue-filter-bar">
          <label className="catalogue-search">
            <IconSearch className="h-4 w-4" />
            <span className="sr-only">Search journeys</span>
            <input type="search" maxLength={100} value={draft.keyword} onChange={(e) => change("keyword", e.target.value)} placeholder="Search a place or a mood" />
          </label>
          <div className="catalogue-desktop-filters">{fields("desktop")}</div>
          <button type="button" className="catalogue-mobile-trigger" aria-haspopup="dialog" aria-controls="catalogue-filter-drawer" onClick={() => dialog.current?.showModal()}>Filters</button>
          <button type="submit" className="catalogue-apply" disabled={pending}>{pending ? "Filtering…" : "Apply filters"}</button>
        </div>
        <p className="catalogue-filter-note">Price and date filters match the same upcoming departure.</p>
        {error ? <p role="alert" className="catalogue-filter-error">{error}</p> : null}
        <div className="catalogue-result-bar">
          <p aria-live="polite">{countLabel}{active && countLabel ? " matching your filters" : ""}</p>
          <label>Sort by
            <select value={draft.sort} onChange={(e) => changeSort(e.target.value as TourSort | "")} disabled={pending}>
              <option value="">Default order</option>
              {TOUR_SORT_OPTIONS.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
            </select>
          </label>
        </div>
      </form>
      {active ? (
        <div className="catalogue-chips" aria-label="Applied filters">
          {groups.filter((group) => group.value).map((group) => (
            <Link key={group.label} href={buildTourHref({ ...filters, [group.fields[0]]: "" })} aria-label={`Remove ${group.label} filter`}>
              {group.label}: {group.value}<span aria-hidden="true"> ×</span>
            </Link>
          ))}
          {filters.sort ? <Link href={buildTourHref({ ...filters, sort: "" })} aria-label="Remove sort">Sort: {TOUR_SORT_OPTIONS.find((option) => option.value === filters.sort)?.label}<span aria-hidden="true"> ×</span></Link> : null}
          <Link href="/tours" className="catalogue-clear">Clear all</Link>
        </div>
      ) : null}
      <dialog ref={dialog} id="catalogue-filter-drawer" data-lenis-prevent className="catalogue-drawer" aria-labelledby="catalogue-drawer-title">
        <form onSubmit={apply}>
          <div className="catalogue-drawer-heading">
            <div>
              <p className="catalogue-eyebrow">Refine the collection</p>
              <h2 id="catalogue-drawer-title">Filter journeys</h2>
            </div>
            <button type="button" onClick={() => dialog.current?.close()} aria-label="Close filters">×</button>
          </div>
          <div className="catalogue-drawer-fields">{fields("mobile")}</div>
          <p className="catalogue-filter-note">Price and date filters match the same upcoming departure.</p>
          {error ? <p role="alert" className="catalogue-filter-error">{error}</p> : null}
          <button type="submit" className="catalogue-apply" disabled={pending}>Apply filters</button>
        </form>
      </dialog>
    </div>
  );
}
