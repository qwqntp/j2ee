"use client";

import { useEffect, useRef, type ReactNode } from "react";
import gsap from "gsap";
import { ScrollTrigger } from "gsap/ScrollTrigger";

const CIRCLE_LENGTH = 2 * Math.PI * 21;

/**
 * Draws the itinerary journey step by step: waypoint circle -> connecting
 * route -> next waypoint. All hidden states are set by GSAP in JS only, so
 * no-JS and reduced-motion visits render the completed timeline as-is.
 */
export function ItineraryTimeline({ children, className }: { children: ReactNode; className?: string }) {
  const ref = useRef<HTMLOListElement>(null);

  useEffect(() => {
    const root = ref.current;
    if (!root) return;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;

    gsap.registerPlugin(ScrollTrigger);
    const ctx = gsap.context(() => {
      const items = gsap.utils.toArray<HTMLElement>("li", root);
      if (!items.length) return;

      const tl = gsap.timeline({
        scrollTrigger: {
          trigger: root,
          start: "top 78%",
          toggleActions: "play none none none",
          once: true,
        },
      });

      items.forEach((li) => {
        const circle = li.querySelector<SVGCircleElement>(".waypointCircle");
        const connector = li.querySelector<SVGPathElement>(".connectorPath");
        const number = li.querySelector<HTMLElement>(".dayNumber");
        const body = li.querySelector<HTMLElement>(".timelineBody");

        if (circle) {
          gsap.set(circle, { strokeDasharray: CIRCLE_LENGTH, strokeDashoffset: CIRCLE_LENGTH });
          tl.to(circle, { strokeDashoffset: 0, duration: 0.55, ease: "power2.inOut" });
        }
        if (number) {
          gsap.set(number, { opacity: 0 });
          tl.to(number, { opacity: 1, duration: 0.25, ease: "power1.out" }, "-=0.18");
        }
        if (body) {
          gsap.set(body, { opacity: 0 });
          tl.to(body, { opacity: 1, duration: 0.5, ease: "power1.out" }, "-=0.12");
        }
        if (connector) {
          const length = connector.getTotalLength();
          gsap.set(connector, { strokeDasharray: length, strokeDashoffset: length });
          tl.to(connector, { strokeDashoffset: 0, duration: 0.5, ease: "sine.inOut" }, ">0.08");
        }
      });
    }, root);

    return () => ctx.revert();
  }, []);

  return (
    <ol ref={ref} className={className}>
      {children}
    </ol>
  );
}
