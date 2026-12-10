"use client";

import { useEffect, useState } from "react";
import { ensureSession } from "@/lib/auth";
import { ApiError, createTourRating, getTourRatings } from "@/lib/api";
import { formatDate } from "@/lib/format";
import {
  ratingsListView,
  ratingsPageControls,
  ratingsPageRequest,
  ratingsStateAfterCreate,
  type RatingsListState,
} from "@/lib/tour-ratings";
import type { TourRatingPage } from "@/lib/types";

type Props = {
  tourId: number;
  bookingId?: number;
  detailPage?: boolean;
};

const STAR_CAPTIONS: Record<number, string> = {
  1: "Not what you hoped for.",
  2: "Room to improve.",
  3: "A good journey.",
  4: "A lovely journey.",
  5: "A journey to remember.",
};

function StampScene() {
  return (
    <svg viewBox="0 0 48 36" className="postage-stamp__icon" aria-hidden="true">
      <circle cx="35" cy="10" r="5" fill="#d9784f" opacity="0.85" />
      <path d="M2 30 L14 16 L22 24 L30 14 L46 30 Z" fill="#214e45" opacity="0.55" />
      <path
        d="M2 33 Q10 29 18 32 T34 32 T46 31"
        fill="none"
        stroke="#214e45"
        strokeWidth="1.6"
        opacity="0.5"
      />
    </svg>
  );
}

function PostageStamp({ compact = false }: { compact?: boolean }) {
  return (
    <span
      aria-hidden="true"
      className={compact ? "postage-stamp postage-stamp--compact" : "postage-stamp"}
    >
      <span className="postage-stamp__inner">
        <span className="postage-stamp__place">Vietnam</span>
        <StampScene />
        <span className="postage-stamp__value">Post</span>
      </span>
    </span>
  );
}

function PostmarkWaves() {
  return (
    <svg aria-hidden="true" viewBox="0 0 96 48" className="postmark-waves">
      <path
        d="M2 12 Q10 6 18 12 T34 12 T50 12 T66 12"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.6"
      />
      <path
        d="M2 24 Q10 18 18 24 T34 24 T50 24 T66 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.6"
      />
      <path
        d="M2 36 Q10 30 18 36 T34 36 T50 36 T66 36"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.6"
      />
      <circle cx="78" cy="24" r="16" fill="none" stroke="currentColor" strokeWidth="1.6" />
    </svg>
  );
}

export function TourRatings({ tourId, bookingId, detailPage = false }: Props) {
  const [page, setPage] = useState<TourRatingPage | null>(null);
  const [listState, setListState] = useState<RatingsListState>({ pageNumber: 0, reloadKey: 0 });
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [rating, setRating] = useState(5);
  const [comment, setComment] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    const { page: requestedPage, size } = ratingsPageRequest(listState.pageNumber);
    getTourRatings(tourId, requestedPage, size)
      .then((result) => {
        if (!active) return;
        setPage(result);
        setLoadError(null);
      })
      .catch((err: unknown) => {
        if (!active) return;
        setPage(null);
        setLoadError(err instanceof ApiError ? err.message : "Could not load reviews. Try again.");
      })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tourId, listState.pageNumber, listState.reloadKey]);

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (bookingId == null || busy) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const session = await ensureSession();
      if (!session) {
        setError("Sign in to rate this journey.");
        return;
      }
      await createTourRating(session.accessToken, tourId, {
        bookingId,
        rating,
        comment: comment.trim() || null,
      });
      setComment("");
      setLoading(true);
      setLoadError(null);
      setListState((current) => ratingsStateAfterCreate(current));
      setNotice("Thanks — your rating is now public.");
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        setNotice("You have already rated this booking.");
      } else {
        setError(err instanceof ApiError ? err.message : "Could not submit your rating. Try again.");
      }
    } finally {
      setBusy(false);
    }
  }

  const ratings = page?.content ?? [];
  const controls = page ? ratingsPageControls(page) : null;
  const view = ratingsListView({
    loading,
    loadError,
    hasPage: page != null,
    ratingCount: page?.ratingCount ?? 0,
  });

  return (
    <section className="postcard-paper rounded-[4px] border border-forest/25 p-6 sm:p-8">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          <p className="eyebrow text-forest/80">Traveller reviews</p>
          <h2 className="mt-2 font-display text-2xl tracking-tight text-charcoal/90 sm:text-3xl">
            {page && page.ratingCount > 0
              ? `${page.averageRating.toFixed(2)} out of 5`
              : loadError && !page
                ? "Reviews unavailable"
                : loading && !page
                  ? "Loading reviews…"
                  : "No reviews yet"}
          </h2>
        </div>
        {page && page.ratingCount > 0 ? (
          <div className="flex shrink-0 items-center gap-3">
            <div
              className="postmark"
              role="img"
              aria-label={`${page.ratingCount} ${page.ratingCount === 1 ? "review" : "reviews"}`}
            >
              <span className="postmark__line">Posted</span>
              <span className="postmark__value">{page.ratingCount}</span>
              <span className="postmark__line">{page.ratingCount === 1 ? "review" : "reviews"}</span>
            </div>
            <PostageStamp />
          </div>
        ) : null}
      </div>

      {view === "loading" ? (
        <div className="postcard vintage-postcard mt-6 p-5 pt-6 sm:p-6 sm:pt-7" aria-busy="true">
          <p className="font-display text-sm italic leading-6 text-[#5b4a3a]">Loading reviews…</p>
          <div aria-hidden="true" className="postcard-lines mt-4 min-h-14 border-t border-dashed border-[#8a6d4f]/40 pt-2" />
        </div>
      ) : view === "error" ? (
        <div className="postcard vintage-postcard mt-6 p-5 pt-6 sm:p-6 sm:pt-7" role="alert">
          <p className="font-script text-3xl leading-none text-forest/85">Could not load reviews</p>
          <p className="mt-2 font-display text-sm italic leading-6 text-[#5b4a3a]">
            {loadError} Your earlier postcards are safe — try loading them again.
          </p>
          <button
            type="button"
            onClick={() => {
              setLoading(true);
              setLoadError(null);
              setListState((current) => ({ ...current, reloadKey: current.reloadKey + 1 }));
            }}
            className="btn-secondary min-h-11 mt-4 border-forest/35 bg-[#fffdf8] px-4 py-2 text-forest-deep shadow-sm hover:border-forest hover:bg-white"
          >
            Retry
          </button>
        </div>
      ) : view === "list" ? (
        <ul className="mt-6 space-y-4">
          {ratings.map((ratingItem, index) => (
            <li key={ratingItem.id} className="postcard vintage-postcard p-4 pt-5 sm:p-5 sm:pt-6">
              <span
                aria-hidden="true"
                className={index % 2 ? "postcard-tape postcard-tape--right" : "postcard-tape"}
              />
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <p className="font-script text-[1.7rem] leading-none text-forest/85">
                    Greetings from Vietnam
                  </p>
                  <p className="mt-2.5 text-[0.6rem] font-semibold uppercase tracking-[0.32em] text-[#8a6d4f]">
                    Post card
                  </p>
                </div>
                <span className="relative shrink-0">
                  <PostmarkWaves />
                  <PostageStamp compact />
                </span>
              </div>
              <div className="mt-4 grid md:grid-cols-2">
                <div className="border-b border-dashed border-[#8a6d4f]/40 pb-3 md:border-b-0 md:border-r md:pb-0 md:pr-5">
                  {ratingItem.comment ? (
                    <p className="postcard-lines whitespace-pre-line font-display text-[0.95rem] italic leading-7 text-[#5b4a3a]">
                      {ratingItem.comment}
                    </p>
                  ) : (
                    <div aria-hidden="true" className="postcard-lines min-h-14" />
                  )}
                  <p className="mt-2 text-right font-script text-xl leading-none text-forest/80">
                    — Traveller
                  </p>
                </div>
                <div className="pt-3 md:pl-5 md:pt-0">
                  <p className="destination-label">Posted</p>
                  <p className="destination-line">{formatDate(ratingItem.createdAt)}</p>
                  <p className="destination-label mt-3.5">Rated</p>
                  <p className="destination-line">
                    <span
                      aria-label={`${ratingItem.rating} out of 5 stars`}
                      className="text-sm tracking-[0.14em] text-terracotta"
                    >
                      {"★".repeat(ratingItem.rating)}{"☆".repeat(5 - ratingItem.rating)}
                    </span>
                    <span className="font-script text-lg leading-none text-terracotta/85">
                      wish you were here
                    </span>
                  </p>
                </div>
              </div>
            </li>
          ))}
        </ul>
      ) : (
        <div className="postcard vintage-postcard relative mt-6 p-5 pt-6 sm:p-6 sm:pt-7">
          <span aria-hidden="true" className="postcard-tape" />
          <div className="flex items-start justify-between gap-3">
            <div>
              <p className="font-script text-3xl leading-none text-forest/85">No postcards yet</p>
              <p className="mt-2 font-display text-sm italic leading-6 text-[#5b4a3a]">
                Reviews appear here after travellers complete their journey.
              </p>
            </div>
            <span className="relative shrink-0">
              <PostmarkWaves />
              <PostageStamp compact />
            </span>
          </div>
          <div aria-hidden="true" className="postcard-lines mt-4 min-h-14 border-t border-dashed border-[#8a6d4f]/40 pt-2" />
        </div>
      )}

      {controls && (!detailPage || (page?.totalPages ?? 0) > 1) ? (
        <nav
          aria-label="Review pages"
          className="mt-6 flex flex-wrap items-center justify-between gap-3 border-t border-dashed border-forest/35 pt-4"
        >
          <p className="font-display text-sm font-medium text-forest-deep">{controls.label}</p>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={controls.previousDisabled}
              onClick={() => {
                setLoading(true);
                setLoadError(null);
                setListState((current) => ({ ...current, pageNumber: Math.max(0, current.pageNumber - 1) }));
              }}
              className="btn-secondary min-h-11 border-forest/35 bg-[#fffdf8] px-4 py-2 text-forest-deep shadow-sm hover:border-forest hover:bg-white disabled:cursor-not-allowed disabled:opacity-70"
            >
              Previous
            </button>
            <button
              type="button"
              disabled={controls.nextDisabled}
              onClick={() => {
                setLoading(true);
                setLoadError(null);
                setListState((current) => ({ ...current, pageNumber: current.pageNumber + 1 }));
              }}
              className="btn-secondary min-h-11 border-forest/35 bg-[#fffdf8] px-4 py-2 text-forest-deep shadow-sm hover:border-forest hover:bg-white disabled:cursor-not-allowed disabled:opacity-70"
            >
              Next
            </button>
          </div>
        </nav>
      ) : null}

      {bookingId != null ? (
        <div className="mt-6 overflow-hidden border border-forest/20 bg-[#fffdf8] shadow-[0_10px_24px_-22px_rgba(23,58,51,0.55)] transition-colors hover:border-forest/40">
          <h3 className="sr-only">Rate this journey</h3>
          <button
            type="button"
            aria-expanded={formOpen}
            aria-controls={`tour-rating-form-${tourId}`}
            onClick={() => setFormOpen((value) => !value)}
            className="envelope-trigger relative block w-full overflow-hidden px-5 py-7 text-left sm:px-6"
          >
            <span aria-hidden="true" className="envelope-flap" />
            <span aria-hidden="true" className="airmail-strip airmail-strip--top" />
            <span aria-hidden="true" className="airmail-strip airmail-strip--bottom" />
            <span className="relative flex items-start justify-between gap-3">
              <span>
                <span className="eyebrow block text-forest">Rate this journey</span>
                <span className="mt-1 block font-display text-xl">Write your postcard</span>
                <span className="mt-1 block text-sm text-muted">
                  {formOpen ? "Seal it up again" : "Tap to open the envelope"}
                </span>
              </span>
              <span className="flex shrink-0 flex-col items-end gap-2">
                <PostageStamp compact />
                <svg
                  aria-hidden="true"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth={1.75}
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  className={`envelope-chevron h-5 w-5 text-forest transition-transform duration-300 ${formOpen ? "rotate-180" : ""}`}
                >
                  <path d="m6 9 6 6 6-6" />
                </svg>
              </span>
            </span>
          </button>
          <div
            id={`tour-rating-form-${tourId}`}
            className="envelope-body grid transition-[grid-template-rows] duration-300 ease-out"
            style={{ gridTemplateRows: formOpen ? "1fr" : "0fr" }}
            data-open={formOpen}
            inert={!formOpen}
          >
            <div className="min-h-0 overflow-hidden">
              <form onSubmit={submit} className="postcard-editor px-5 pb-6 pt-5 sm:px-6">
                <fieldset
                  className="border-b border-dashed border-forest/20 pb-5"
                  aria-describedby={`rating-caption-${tourId}`}
                >
                  <legend className="postcard-form-heading">How was your journey?</legend>
                  <div className="mt-3 flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
                    <div className="postcard-stars">
                      {[1, 2, 3, 4, 5].map((value) => (
                        <label
                          key={value}
                          className="postcard-star"
                          data-filled={value <= rating}
                        >
                          <input
                            type="radio"
                            name={`tour-rating-${tourId}`}
                            value={value}
                            checked={rating === value}
                            onChange={() => setRating(value)}
                            aria-label={`${value} ${value === 1 ? "star" : "stars"}`}
                            className="postcard-star__input"
                          />
                          <svg
                            aria-hidden="true"
                            viewBox="0 0 24 24"
                            className="postcard-star__icon"
                          >
                            <path d="M12 2.8l2.9 5.9 6.5.9-4.7 4.6 1.1 6.5-5.8-3.1-5.8 3.1 1.1-6.5L2.6 9.6l6.5-.9z" />
                          </svg>
                        </label>
                      ))}
                    </div>
                    <p
                      id={`rating-caption-${tourId}`}
                      aria-live="polite"
                      className="postcard-rating-caption"
                    >
                      {STAR_CAPTIONS[rating]}
                    </p>
                  </div>
                </fieldset>

                <div className="pt-5">
                  <label
                    htmlFor={`tour-comment-${tourId}`}
                    className="postcard-form-heading"
                  >
                    A note from your journey.
                  </label>
                  <textarea
                    id={`tour-comment-${tourId}`}
                    value={comment}
                    maxLength={2000}
                    onChange={(event) => setComment(event.target.value)}
                    rows={4}
                    placeholder="Tell us what made this journey special..."
                    className="postcard-writing-lines postcard-lines mt-3 w-full resize-y"
                  />
                </div>

                <div className="mt-5 flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
                  <div className="min-w-0">
                    {error ? (
                      <p role="alert" className="border-l-2 border-terracotta/70 pl-3 text-sm text-terracotta">
                        {error}
                      </p>
                    ) : null}
                    {notice ? (
                      <p role="status" className="font-display text-sm italic text-forest">
                        {notice}
                      </p>
                    ) : null}
                  </div>
                  <button
                    type="submit"
                    disabled={busy}
                    className="postcard-send w-full shrink-0 sm:w-auto"
                  >
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth={1.7}
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      className="size-4"
                    >
                      <path d="m22 2-7 20-4-9-9-4Z" />
                      <path d="M22 2 11 13" />
                    </svg>
                    {busy ? "Sending…" : "Send postcard"}
                  </button>
                </div>
              </form>
            </div>
          </div>
        </div>
      ) : null}
    </section>
  );
}
