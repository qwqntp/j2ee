"use client";

import { useEffect, useRef, useState, type TouchEvent } from "react";
import Link from "next/link";
import gsap from "gsap";
import { IconArrowRight } from "@/components/icons";
import { Photo } from "@/components/photo";
import { destinations, type EditorialDestination } from "@/lib/editorial";

const pad = (value: number) => String(value).padStart(2, "0");
// Every print tilts the same way, like photos taped into a journal
// by hand.
const FRAME_ROTATION = -1;
const prefersReducedMotion = () =>
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;

export function HomeStory() {
  const [index, setIndex] = useState(0);
  const [prevIndex, setPrevIndex] = useState<number | null>(null);
  const directionRef = useRef(1);
  const firstRenderRef = useRef(true);
  const rootRef = useRef<HTMLDivElement>(null);
  const touchRef = useRef<{ x: number; y: number } | null>(null);
  const animatingRef = useRef(false);
  const pendingRef = useRef<{ target: number; direction: number } | null>(null);
  const decodedRef = useRef<Set<number>>(new Set());
  const inflightRef = useRef<Map<number, Promise<void>>>(new Map());

  const total = destinations.length;

  function ensureDecoded(target: number): Promise<void> {
    if (decodedRef.current.has(target)) return Promise.resolve();
    const existing = inflightRef.current.get(target);
    if (existing) return existing;

    const promise = (async () => {
      try {
        const img = rootRef.current?.querySelectorAll<HTMLImageElement>(
          ".brochure-sheet img",
        )[target];
        if (img) {
          if (!img.complete || img.naturalWidth === 0) {
            await Promise.race([
              new Promise<void>((resolve) => {
                img.addEventListener("load", () => resolve(), { once: true });
                img.addEventListener("error", () => resolve(), { once: true });
              }),
              new Promise<void>((resolve) => setTimeout(resolve, 700)),
            ]);
          }
          if (img.naturalWidth > 0) await img.decode().catch(() => undefined);
        }
      } catch {
        // Graceful fallback: transition proceeds with the image as-is.
      }
      decodedRef.current.add(target);
      inflightRef.current.delete(target);
    })();

    inflightRef.current.set(target, promise);
    return promise;
  }

  // Warm the decode cache for every destination after mount so navigation
  // never waits on the network in practice.
  useEffect(() => {
    let cancelled = false;
    const timer = window.setTimeout(() => {
      rootRef.current
        ?.querySelectorAll<HTMLImageElement>(".brochure-sheet img")
        .forEach((img, imgIndex) => {
          img
            .decode()
            .then(() => {
              if (!cancelled) decodedRef.current.add(imgIndex);
            })
            .catch(() => undefined);
        });
    }, 600);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, []);

  async function startTransition(wrapped: number, direction: number) {
    if (wrapped === index) return;
    animatingRef.current = true;
    directionRef.current = direction;
    if (!prefersReducedMotion()) {
      await ensureDecoded(wrapped);
      setPrevIndex(index);
    }
    setIndex(wrapped);
  }

  function drainPending() {
    const pending = pendingRef.current;
    pendingRef.current = null;
    if (pending && pending.target !== index) {
      void startTransition(pending.target, pending.direction);
    }
  }

  function goTo(nextIndex: number, direction: number) {
    const wrapped = ((nextIndex % total) + total) % total;
    if (animatingRef.current) {
      pendingRef.current = { target: wrapped, direction };
      directionRef.current = direction;
      return;
    }
    if (wrapped === index) return;
    void startTransition(wrapped, direction);
  }

  const navigationBase = () => pendingRef.current?.target ?? index;
  const showNext = () => goTo(navigationBase() + 1, 1);
  const showPrevious = () => goTo(navigationBase() - 1, -1);

  useEffect(() => {
    const root = rootRef.current;
    if (!root) return;
    if (firstRenderRef.current) {
      firstRenderRef.current = false;
      return;
    }
    if (prefersReducedMotion()) {
      animatingRef.current = false;
      drainPending();
      return;
    }

    const ctx = gsap.context(() => {
      const tl = gsap.timeline({
        onComplete: () => {
          setPrevIndex(null);
          animatingRef.current = false;
          drainPending();
        },
      });

      // Simple swap: the incoming photo crossfades over the outgoing one
      // (prev layer beneath, removed on complete) with a slight settle;
      // title and text fade in place; the progress line tweens between
      // the previous and current fractions.
      tl.fromTo(
        ".brochure-sheet.is-current .brochure-progress span",
        { width: `${(((prevIndex ?? index) + 1) / total) * 100}%` },
        { width: `${((index + 1) / total) * 100}%`, duration: 0.65, ease: "power2.inOut" },
        0,
      ).fromTo(
        ".brochure-sheet.is-current .brochure-photo > img",
        { opacity: 0, scale: 1.04 },
        { opacity: 1, scale: 1, duration: 0.65, ease: "power2.out" },
        0,
      )
        .fromTo(
          ".brochure-sheet.is-current .brochure-title-line",
          { yPercent: 110 },
          { yPercent: 0, duration: 0.35, ease: "power3.out" },
          0.15,
        )
        .fromTo(
          ".brochure-sheet.is-current .brochure-fade",
          { opacity: 0, y: 10 },
          { opacity: 1, y: 0, duration: 0.35, ease: "power2.out", stagger: 0.06 },
          0.25,
        );
    }, root);
    return () => {
      ctx.revert();
    };
    // drainPending intentionally reads the index of the completed render.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [index]);

  function onTouchStart(event: TouchEvent<HTMLDivElement>) {
    const touch = event.touches[0];
    touchRef.current = touch ? { x: touch.clientX, y: touch.clientY } : null;
  }

  function onTouchEnd(event: TouchEvent<HTMLDivElement>) {
    const start = touchRef.current;
    touchRef.current = null;
    if (!start) return;
    const touch = event.changedTouches[0];
    if (!touch) return;
    const dx = touch.clientX - start.x;
    const dy = touch.clientY - start.y;
    if (Math.abs(dx) > 48 && Math.abs(dx) > Math.abs(dy) * 1.2) {
      if (dx < 0) showNext();
      else showPrevious();
    }
  }

  function renderSheet(destination: EditorialDestination, sheetIndex: number) {
    const isCurrent = sheetIndex === index;
    return (
      <div
        key={destination.name}
        className={`brochure-sheet${isCurrent ? " is-current" : ""}`}
        hidden={!isCurrent}
      >
        <div
          className="brochure-photo-frame"
          style={{ transform: `rotate(${FRAME_ROTATION}deg)` }}
        >
          <div className="brochure-photo">
            {isCurrent && prevIndex !== null && prevIndex !== sheetIndex ? (
              <div className="brochure-photo-prev" aria-hidden="true">
                <Photo src={destinations[prevIndex].image} alt="" eager sizes="(min-width: 1024px) 55vw, 100vw" />
              </div>
            ) : null}
            <Photo src={destination.image} alt={destination.alt} eager sizes="(min-width: 1024px) 55vw, 100vw" />
            <p className="brochure-counter" aria-live={isCurrent ? "polite" : undefined}>
              <span>{pad(sheetIndex + 1)}</span> / {pad(total)}
            </p>
          </div>
          <span className="brochure-tape brochure-tape-tl" aria-hidden="true" />
          <span className="brochure-tape brochure-tape-br" aria-hidden="true" />
          <p className="brochure-caption" aria-hidden="true">{destination.alt}</p>
        </div>
        <div className="brochure-sheet-text">
          <p className="brochure-folio brochure-fade">Vietnam · Field notes — Nº {pad(sheetIndex + 1)}</p>
          <p className="brochure-region brochure-fade">{destination.region}</p>
          <h3 className="brochure-title">
            <span className="brochure-title-mask">
              <span className="brochure-title-line">{destination.name}</span>
            </span>
          </h3>
          <p className="brochure-desc brochure-fade">{destination.description}</p>
          <p className="brochure-index-heading">Places to wander</p>
          <ul className="brochure-index">
            {destinations.map((item, itemIndex) => (
              <li key={item.name}>
                {isCurrent ? (
                  <button
                    type="button"
                    className={`brochure-index-btn${itemIndex === sheetIndex ? " is-active" : ""}`}
                    aria-current={itemIndex === sheetIndex ? "true" : undefined}
                    aria-label={`Show ${item.name}`}
                    onClick={() => goTo(itemIndex, itemIndex > index ? 1 : -1)}
                  >
                    <span className="brochure-index-num">{pad(itemIndex + 1)}</span>
                    <span className="brochure-index-name">{item.name}</span>
                  </button>
                ) : (
                  <span className={`brochure-index-btn${itemIndex === sheetIndex ? " is-active" : ""}`}>
                    <span className="brochure-index-num">{pad(itemIndex + 1)}</span>
                    <span className="brochure-index-name">{item.name}</span>
                  </span>
                )}
              </li>
            ))}
          </ul>
          <div className="brochure-controls">
            {isCurrent ? (
              <>
                <button type="button" className="brochure-nav" onClick={showPrevious} aria-label="Previous destination">
                  <IconArrowRight className="rotate-180 h-4 w-4" />
                </button>
                <button type="button" className="brochure-nav" onClick={showNext} aria-label="Next destination">
                  <IconArrowRight className="h-4 w-4" />
                </button>
              </>
            ) : (
              <>
                <span className="brochure-nav" aria-hidden="true"><IconArrowRight className="rotate-180 h-4 w-4" /></span>
                <span className="brochure-nav" aria-hidden="true"><IconArrowRight className="h-4 w-4" /></span>
              </>
            )}
            <div className="brochure-progress" aria-hidden="true">
              <span style={{ width: `${((sheetIndex + 1) / total) * 100}%` }} />
            </div>
          </div>
        </div>
      </div>
    );
  }

  return (
    <section id="destinations" className="home-story" aria-labelledby="home-story-title">
      <div className="shell home-story-heading reveal">
        <p className="eyebrow">Destinations</p>
        <h2 id="home-story-title" className="font-display">
          Four places worth slowing down for.
        </h2>
        <p>Start with the landscape. Each of these regions rewards a little more time than the guidebook allows.</p>
        <Link className="home-story-link" href="/tours">See all journeys <span aria-hidden="true">→</span></Link>
      </div>
      <div className="shell">
        <div
          className="brochure"
          ref={rootRef}
          role="region"
          aria-label="Destination brochure"
          onTouchStart={onTouchStart}
          onTouchEnd={onTouchEnd}
        >
          {destinations.map((destination, sheetIndex) => renderSheet(destination, sheetIndex))}
        </div>
      </div>
    </section>
  );
}
