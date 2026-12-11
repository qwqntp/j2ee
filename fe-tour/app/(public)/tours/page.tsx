import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { connection } from "next/server";
import { Suspense } from "react";
import { CatalogueAtlas } from "@/components/catalogue-atlas";
import { EmptyState } from "@/components/empty-state";
import { IconCompass } from "@/components/icons";
import { JourneyEntry } from "@/components/journey-entry";
import { Pagination } from "@/components/pagination";
import { JourneyGridSkeleton } from "@/components/skeleton";
import { TourFiltersForm } from "@/components/tour-filters";
import { ApiError } from "@/lib/api";
import {
  buildTourHref,
  hasActiveTourFilters,
  parseTourPage,
  readTourFilters,
  tourOutOfRangeRedirectHref,
  type TourSearchParams,
} from "@/lib/tour-filters";
import { loadTourDestinations, loadTours } from "@/lib/tours";

export const metadata: Metadata = {
  title: "Journeys",
  description:
    "Small-group journeys across Vietnam — filter by destination, price, dates and duration, then pick the departure that fits.",
};

type Props = { searchParams: Promise<TourSearchParams> };

export default function ToursPage({ searchParams }: Props) {
  return (
    <div className="catalogue-page">
      <CatalogueAtlas />
      <section className="shell catalogue-intro">
        <div className="catalogue-intro-inner">
          <div>
            <p className="catalogue-eyebrow">Hành trình · The collection</p>
            <h1>Journeys worth taking.</h1>
          </div>
          <div className="catalogue-intro-aside">
            <span className="catalogue-mark" aria-hidden="true">
              <IconCompass className="h-5 w-5" />
            </span>
            <p>
              A collection of thoughtful journeys through Vietnam&apos;s landscapes, culture and
              quieter corners.
            </p>
          </div>
        </div>
      </section>
      <section className="shell catalogue-results">
        <Suspense fallback={<JourneyGridSkeleton count={6} />}>
          <TourResults searchParams={searchParams} />
        </Suspense>
      </section>
    </div>
  );
}

async function TourResults({ searchParams }: { searchParams: Promise<TourSearchParams> }) {
  const params = await searchParams;
  const filters = readTourFilters(params);
  const page = parseTourPage(params);
  const active = hasActiveTourFilters(filters);

  await connection();

  let result: Awaited<ReturnType<typeof loadTours>> | null = null;
  let backendError: string | null = null;
  const destinations = await loadTourDestinations();

  try {
    result = await loadTours(filters, page);
  } catch (error) {
    if (error instanceof ApiError && error.status === 400) {
      backendError = error.message;
    } else {
      throw error;
    }
  }

  if (!result) {
    return (
      <>
        <TourFiltersForm key={buildTourHref(filters)} filters={filters} destinations={destinations} />
        <div
          role="alert"
          className="mt-8 rounded-[4px] border border-terracotta/40 bg-terracotta/10 p-5"
        >
          <p className="font-medium text-terracotta">These filters could not be applied.</p>
          <p className="mt-1 text-sm leading-6 text-muted">{backendError}</p>
          <Link href="/tours" className="btn-secondary mt-4">
            Clear filters
          </Link>
        </div>
      </>
    );
  }

  // A page past the end (e.g. ?page=999) redirects to the last page instead
  // of rendering a "Page 1000 of 8" label above an empty grid.
  const lastPageHref = tourOutOfRangeRedirectHref(filters, page, result.totalPages);
  if (lastPageHref) redirect(lastPageHref);

  const outOfRange = result.content.length === 0 && result.totalElements > 0;
  const countLabel =
    result.totalElements === 1 ? "1 journey" : `${result.totalElements} journeys`;
  const keyword = filters.keyword;

  return (
    <>
      <TourFiltersForm key={buildTourHref(filters)} filters={filters} destinations={destinations} countLabel={countLabel} />

      {result.content.length === 0 ? (
        <div className="catalogue-empty">
          <EmptyState
            title={outOfRange ? "No journeys on this page." : "No journeys found."}
            description={
              outOfRange
                ? "That page is past the end of the collection. Head back to the first page to keep browsing."
                : active
                  ? keyword
                    ? `Nothing matched these filters, including “${keyword}”. Try a broader search or remove a filter.`
                    : "Nothing matched these filters. Try widening the dates, price or duration."
                  : "There are no published journeys just yet. Check back soon, or write to us and we will help you plan."
            }
            action={
              outOfRange
                ? { href: buildTourHref(filters, 0), label: "First page" }
                : active
                  ? { href: "/tours", label: "Clear filters" }
                  : undefined
            }
          />
        </div>
      ) : (
        <div className="catalogue-grid">
          {result.content.map((tour) => (
            <JourneyEntry key={tour.id} tour={tour} />
          ))}
        </div>
      )}

      <Pagination
        page={result.page}
        totalPages={result.totalPages}
        hasPrevious={result.hasPrevious}
        hasNext={result.hasNext}
        hrefFor={(target) => buildTourHref(filters, target)}
      />
    </>
  );
}
