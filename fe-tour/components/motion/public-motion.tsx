"use client";

import { useEffect, useRef } from "react";
import { usePathname } from "next/navigation";
import Lenis from "lenis";
import gsap from "gsap";
import { ScrollTrigger } from "gsap/ScrollTrigger";
import { shouldEnableSmoothScroll } from "@/lib/motion/config";

export function PublicMotionProvider({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  const lenisRef = useRef<Lenis | null>(null);
  const openDialogsRef = useRef<Set<HTMLDialogElement>>(new Set());

  useEffect(() => {
    (window as Window & { __motionReady?: boolean }).__motionReady = true;
  }, []);

  useEffect(() => {
    gsap.registerPlugin(ScrollTrigger);

    let lenis: Lenis | null = null;
    let raf: ((time: number) => void) | null = null;
    let unsubscribeScroll: (() => void) | null = null;

    const destroyLenis = () => {
      if (!lenis) return;
      if (raf) gsap.ticker.remove(raf);
      unsubscribeScroll?.();
      lenis.destroy();
      gsap.ticker.lagSmoothing(1000, 16);
      lenis = null;
      lenisRef.current = null;
      raf = null;
      unsubscribeScroll = null;
    };

    const reducedMotionQuery = window.matchMedia("(prefers-reduced-motion: reduce)");
    const coarsePointerQuery = window.matchMedia("(pointer: coarse)");

    const sync = () => {
      const enabled = shouldEnableSmoothScroll({
        reducedMotion: reducedMotionQuery.matches,
        coarsePointer: coarsePointerQuery.matches,
      });
      if (enabled && !lenis) {
        const instance = new Lenis({
          lerp: 0.1,
          smoothWheel: true,
          syncTouch: false,
          anchors: { offset: -96 },
        });
        lenis = instance;
        lenisRef.current = instance;
        unsubscribeScroll = instance.on("scroll", ScrollTrigger.update);
        raf = (time: number) => {
          instance.raf(time * 1000);
        };
        gsap.ticker.add(raf);
        gsap.ticker.lagSmoothing(0);
        if (openDialogsRef.current.size > 0) instance.stop();
      } else if (!enabled && lenis) {
        destroyLenis();
      }
    };

    const onToggle = (event: Event) => {
      const target = event.target;
      if (!(target instanceof HTMLDialogElement)) return;
      const newState = (event as ToggleEvent).newState;
      if (newState === "open" || (newState === undefined && target.open)) {
        openDialogsRef.current.add(target);
      } else {
        openDialogsRef.current.delete(target);
      }
      if (openDialogsRef.current.size > 0) {
        lenisRef.current?.stop();
      } else {
        lenisRef.current?.start();
      }
    };

    document.addEventListener("toggle", onToggle, true);
    reducedMotionQuery.addEventListener("change", sync);
    coarsePointerQuery.addEventListener("change", sync);
    sync();

    return () => {
      document.removeEventListener("toggle", onToggle, true);
      reducedMotionQuery.removeEventListener("change", sync);
      coarsePointerQuery.removeEventListener("change", sync);
      destroyLenis();
    };
  }, []);

  useEffect(() => {
    const lenis = lenisRef.current;
    if (!lenis) return;
    openDialogsRef.current.clear();
    lenis.start();
    const hash = window.location.hash;
    const element = hash.length > 1 ? document.getElementById(hash.slice(1)) : null;
    if (element) {
      lenis.scrollTo(element, { offset: -96 });
    } else {
      lenis.scrollTo(0, { immediate: true, force: true });
    }
    let firstFrame = 0;
    let secondFrame = 0;
    firstFrame = requestAnimationFrame(() => {
      secondFrame = requestAnimationFrame(() => {
        ScrollTrigger.refresh();
      });
    });
    return () => {
      cancelAnimationFrame(firstFrame);
      cancelAnimationFrame(secondFrame);
    };
  }, [pathname]);

  return <>{children}</>;
}
