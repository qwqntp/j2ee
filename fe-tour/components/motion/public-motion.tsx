"use client";

import { Suspense, useEffect, useRef, useState } from "react";
import { usePathname } from "next/navigation";
import Lenis from "lenis";
import gsap from "gsap";
import { ScrollTrigger } from "gsap/ScrollTrigger";
import { shouldEnableSmoothScroll } from "@/lib/motion/config";

const REVEAL_MARK = "data-motion-bound";

export function PublicMotionProvider({ children }: { children: React.ReactNode }) {
  return (
    <>
      {children}
      <Suspense fallback={null}>
        <MotionRuntime />
      </Suspense>
    </>
  );
}

function MotionRuntime() {
  const pathname = usePathname();
  const [motionEpoch, setMotionEpoch] = useState(0);
  const lenisRef = useRef<Lenis | null>(null);
  const openDialogsRef = useRef<Set<HTMLDialogElement>>(new Set());
  const scrollTriggerConfiguredRef = useRef(false);
  const boundRevealsRef = useRef<WeakSet<HTMLElement>>(new WeakSet());
  const setupRanRef = useRef(false);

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
      gsap.ticker.lagSmoothing(500, 33);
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
      document.documentElement.classList.toggle(
        "motion-dialog-open",
        openDialogsRef.current.size > 0,
      );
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
      document.documentElement.classList.remove("motion-dialog-open");
      document.removeEventListener("toggle", onToggle, true);
      reducedMotionQuery.removeEventListener("change", sync);
      coarsePointerQuery.removeEventListener("change", sync);
      destroyLenis();
    };
  }, []);

  useEffect(() => {
    const lenis = lenisRef.current;
    openDialogsRef.current.clear();
    document.documentElement.classList.remove("motion-dialog-open");
    if (!lenis) return;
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

  useEffect(() => {
    const query = window.matchMedia("(prefers-reduced-motion: reduce)");
    const onChange = () => setMotionEpoch((epoch) => epoch + 1);
    query.addEventListener("change", onChange);
    return () => query.removeEventListener("change", onChange);
  }, []);

  useEffect(() => {
    gsap.registerPlugin(ScrollTrigger);

    const reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const root: HTMLElement =
      document.querySelector<HTMLElement>(".storefront") ?? document.body;
    const header = root.querySelector<HTMLElement>(".site-header");
    const clearRevealMarks = () =>
      root
        .querySelectorAll(`[${REVEAL_MARK}]`)
        .forEach((el) => el.removeAttribute(REVEAL_MARK));

    let cancelled = false;
    let ctx: gsap.Context | null = null;
    let mm: ReturnType<typeof gsap.matchMedia> | null = null;
    let observer: MutationObserver | null = null;
    const extraTriggers: ScrollTrigger[] = [];
    const revealTweens: Array<ReturnType<typeof gsap.to>> = [];

    const refresh = () => {
      if (!cancelled) ScrollTrigger.refresh();
    };

    const revealNow = (els: HTMLElement[]) => {
      const fresh = els.filter((el) => !el.hasAttribute(REVEAL_MARK));
      if (fresh.length === 0) return;
      fresh.forEach((el) => el.setAttribute(REVEAL_MARK, ""));
      revealTweens.push(
        gsap.to(fresh, {
          opacity: 1,
          y: 0,
          duration: 0.8,
          stagger: 0.08,
          ease: "power2.out",
          overwrite: true,
        }),
      );
    };

    const revealPassed = () => {
      const passed = Array.from(root.querySelectorAll<HTMLElement>(".reveal")).filter(
        (el) => !el.hasAttribute(REVEAL_MARK) && el.getBoundingClientRect().bottom < 0,
      );
      if (passed.length > 0) revealNow(passed);
    };

    const onRevealScroll = () => revealPassed();

    const markReady = () => {
      (window as Window & { __motionReady?: boolean }).__motionReady = true;
    };

    const setup = () => {
      if (cancelled) return;
      setupRanRef.current = true;
      // The boot watchdog already forced content visible. Terminal safe
      // mode for this session: keep the class, skip choreography entirely.
      if (document.documentElement.classList.contains("motion-fallback")) {
        markReady();
        return;
      }
      // Arm the watchdog only now: before this line the 4s fallback in the
      // boot script can still rescue a stalled load.
      markReady();
      document.fonts?.ready.then(refresh).catch(() => undefined);
      let firstRefresh = 0;
      let secondRefresh = 0;
      firstRefresh = requestAnimationFrame(() => {
        secondRefresh = requestAnimationFrame(refresh);
      });
      setupFrameIds.push(firstRefresh, secondRefresh);

      // A rebuilt context must re-bind reveals that streamed in earlier.
      boundRevealsRef.current = new WeakSet();
      const boundReveals = boundRevealsRef.current;

      const bindReveal = (el: HTMLElement) => {
        if (boundReveals.has(el)) return;
        boundReveals.add(el);
        if (el.getBoundingClientRect().bottom < 0) {
          revealNow([el]);
          return;
        }
        const trigger = ScrollTrigger.create({
          trigger: el,
          start: "top 85%",
          once: true,
          onEnter: () => revealNow([el]),
        });
        extraTriggers.push(trigger);
      };

      try {
        if (!scrollTriggerConfiguredRef.current) {
          ScrollTrigger.config({ ignoreMobileResize: true });
          scrollTriggerConfiguredRef.current = true;
        }
        document.documentElement.classList.remove("motion-fallback");

        ctx = gsap.context(() => {
          if (!reducedMotion) {
            const photo = root.querySelector(".home-hero-photo");
            const copyChildren = gsap.utils.toArray<HTMLElement>(".home-hero-copy > *", root);
            const caption = root.querySelector(".home-hero-caption");
            if (photo || copyChildren.length > 0 || caption) {
              const heroTimeline = gsap.timeline({ defaults: { ease: "power3.out" } });
              if (photo) {
                heroTimeline.to(photo, { opacity: 1, scale: 1, duration: 1.2 }, 0);
              }
              if (copyChildren.length > 0) {
                heroTimeline.to(
                  copyChildren,
                  { opacity: 1, y: 0, duration: 0.7, stagger: 0.08 },
                  0.12,
                );
              }
              if (caption) {
                heroTimeline.to(caption, { opacity: 1, y: 0, duration: 0.7 }, 0.52);
              }
            }

            const introChildren = gsap.utils.toArray<HTMLElement>(".page-intro > *", root);
            if (introChildren.length > 0) {
              gsap.to(introChildren, {
                opacity: 1,
                y: 0,
                duration: 0.55,
                stagger: 0.07,
                ease: "power2.out",
              });
            }

            const reveals = gsap.utils.toArray<HTMLElement>(".reveal", root);
            reveals.forEach((el) => boundReveals.add(el));
            if (reveals.length > 0) {
              ScrollTrigger.batch(reveals, {
                start: "top 85%",
                once: true,
                onEnter: (batch) =>
                  revealNow(
                    batch.filter((el): el is HTMLElement => el instanceof HTMLElement),
                  ),
              });
            }
          }

          if (header) {
            ScrollTrigger.create({
              start: 24,
              end: "max",
              onToggle: (self) => header.toggleAttribute("data-scrolled", self.isActive),
            });
          }
        }, root);

        if (!reducedMotion) {
          mm = gsap.matchMedia();
          mm.add("(min-width: 768px)", () => {
            gsap.utils.toArray<HTMLElement>(".parallax img", root).forEach((img) => {
              // Pin GSAP's transform scale to 1: the crop lives in the CSS
              // independent scale property, which GSAP would otherwise absorb.
              gsap.fromTo(
                img,
                { yPercent: -3, scaleX: 1, scaleY: 1 },
                {
                  yPercent: 3,
                  scaleX: 1,
                  scaleY: 1,
                  ease: "none",
                  scrollTrigger: {
                    trigger: img.parentElement ?? img,
                    start: "top bottom",
                    end: "bottom top",
                    scrub: 0.6,
                  },
                },
              );
              img.style.scale = "";
              img.style.translate = "";
              img.style.rotate = "";
            });
          });

          // Suspense can stream .reveal elements in after this context exists.
          observer = new MutationObserver((mutations) => {
            try {
              const found: HTMLElement[] = [];
              for (const mutation of mutations) {
                for (const node of mutation.addedNodes) {
                  if (!(node instanceof HTMLElement)) continue;
                  if (node.classList.contains("reveal")) found.push(node);
                  node.querySelectorAll<HTMLElement>(".reveal").forEach((el) => found.push(el));
                }
              }
              const fresh = found.filter((el) => !boundReveals.has(el));
              if (fresh.length === 0) return;
              fresh.forEach(bindReveal);
              requestAnimationFrame(refresh);
            } catch {
              document.documentElement.classList.add("motion-fallback");
            }
          });
          observer.observe(root, { childList: true, subtree: true });
          revealPassed();
          window.addEventListener("scroll", onRevealScroll, { passive: true });
        }
      } catch {
        document.documentElement.classList.add("motion-fallback");
      }
    };

    // Wait for hydration to finish before touching the DOM: GSAP inline
    // styles or attributes set earlier mismatch React's hydration pass.
    const setupFrameIds: number[] = [];
    let firstFrame = 0;
    let secondFrame = 0;
    const scheduleSetup = () => {
      firstFrame = requestAnimationFrame(() => {
        secondFrame = requestAnimationFrame(setup);
      });
    };
    const onLoad = () => scheduleSetup();
    if (document.readyState === "complete") {
      // Load already fired. Only a setup that has already run may go
      // synchronous (client navigation / reduced-motion toggle: cleanup
      // and setup in one task, no paint, no brief re-hide). The first
      // setup still defers two frames — load-before-hydration is exactly
      // the streamed-Suspense race the deferral prevents, and a cancelled
      // first mount (StrictMode) leaves setupRanRef false.
      if (setupRanRef.current) {
        setup();
      } else {
        scheduleSetup();
      }
    } else {
      window.addEventListener("load", onLoad, { once: true });
    }

    return () => {
      cancelled = true;
      window.removeEventListener("load", onLoad);
      window.removeEventListener("scroll", onRevealScroll);
      cancelAnimationFrame(firstFrame);
      cancelAnimationFrame(secondFrame);
      setupFrameIds.forEach((id) => cancelAnimationFrame(id));
      observer?.disconnect();
      clearRevealMarks();
      extraTriggers.forEach((trigger) => trigger.kill());
      revealTweens.forEach((tween) => tween.kill());
      mm?.revert();
      ctx?.revert();
      header?.removeAttribute("data-scrolled");
    };
  }, [pathname, motionEpoch]);

  return null;
}
