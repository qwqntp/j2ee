"use client";

import { Suspense, useEffect, useRef, useState } from "react";
import { usePathname } from "next/navigation";
import Lenis from "lenis";
import gsap from "gsap";
import { ScrollTrigger } from "gsap/ScrollTrigger";
import { shouldEnableSmoothScroll } from "@/lib/motion/config";
import { shouldPinHomeStory } from "@/lib/motion/home-story";

// GSAP's power2.out / power3.out easing curves as CSS/WAAPI beziers.
const EASE_OUT = "cubic-bezier(0.215, 0.61, 0.355, 1)";
const EASE_HERO = "cubic-bezier(0.19, 1, 0.22, 1)";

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

    let cancelled = false;
    let ctx: gsap.Context | null = null;
    let mm: ReturnType<typeof gsap.matchMedia> | null = null;
    let observer: MutationObserver | null = null;
    let heroObserver: IntersectionObserver | null = null;
    const extraTriggers: ScrollTrigger[] = [];
    const revealTweens: Array<{ kill: () => void }> = [];
    const waapiAnimations: Animation[] = [];
    let inkTimeline: gsap.core.Timeline | null = null;
    const revealedEls = new WeakSet<HTMLElement>();
    const setupFrameIds: number[] = [];

    // Entrance/reveal animations run through WAAPI instead of GSAP
    // inline styles: WAAPI effects never mutate element attributes, so
    // starting one before React hydrates that subtree cannot trip the
    // hydration attribute compare (GSAP inline styles did).
    const animateWithTracking = (
      el: Element,
      keyframes: Keyframe[],
      options: KeyframeAnimationOptions,
    ): Animation => {
      const animation = el.animate(keyframes, { ...options, fill: "both" });
      waapiAnimations.push(animation);
      return animation;
    };

    const refresh = () => {
      if (!cancelled) ScrollTrigger.refresh();
    };

    const revealNow = (els: HTMLElement[]) => {
      const fresh = els.filter((el) => !revealedEls.has(el));
      fresh.forEach((el, index) => {
        revealedEls.add(el);
        animateWithTracking(
          el,
          [
            { opacity: 0, transform: "translateY(24px)" },
            { opacity: 1, transform: "translateY(0)" },
          ],
          { duration: 800, delay: index * 80, easing: EASE_OUT },
        );
      });
    };

    const revealPassed = () => {
      const passed = Array.from(root.querySelectorAll<HTMLElement>(".reveal")).filter(
        (el) => !revealedEls.has(el) && el.getBoundingClientRect().bottom < 0,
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

      const animatedIntroChildren = new WeakSet<HTMLElement>();
      let heroPlayed = false;

      const playHero = () => {
        if (heroPlayed) return;
        const photo = root.querySelector(".home-hero-photo");
        const headline = root.querySelector<HTMLElement>(".home-hero-headline");
        const copyChildren = gsap.utils
          .toArray<HTMLElement>(".home-hero-copy > *", root)
          .filter((el) => el !== headline);
        const caption = root.querySelector(".home-hero-caption");
        if (!photo && copyChildren.length === 0 && !caption && !headline) return;
        heroPlayed = true;
        const rise: Keyframe[] = [
          { opacity: 0, transform: "translateY(18px)" },
          { opacity: 1, transform: "translateY(0)" },
        ];
        if (photo) {
          animateWithTracking(
            photo,
            [
              { opacity: 0.7, transform: "scale(1.06)" },
              { opacity: 1, transform: "scale(1)" },
            ],
            { duration: 1200, easing: EASE_HERO },
          );
        }

        if (headline) {
          const inkSpans = Array.from(
            headline.querySelectorAll<HTMLElement>(".home-hero-ink"),
          );
          const masks = Array.from(headline.querySelectorAll<SVGMaskElement>("mask"));
          const floods = Array.from(
            headline.querySelectorAll<SVGRectElement>(".home-hero-ink-flood"),
          );
          masks.forEach((maskEl, index) => {
            const el = inkSpans[index];
            if (!el) return;
            const width = Math.max(1, Math.round(el.offsetWidth));
            const height = Math.max(1, Math.round(el.offsetHeight));
            maskEl.setAttribute("x", "0");
            maskEl.setAttribute("y", "0");
            maskEl.setAttribute("width", String(width));
            maskEl.setAttribute("height", String(height));
            maskEl
              .querySelector(".home-hero-ink-scale")
              ?.setAttribute("transform", `scale(${width / 100} ${height / 100})`);
            const mask = el.dataset.inkMask;
            if (mask) {
              el.style.maskImage = mask;
              el.style.webkitMaskImage = mask;
            }
          });
          headline.setAttribute("data-ink-active", "true");
          if (floods.length > 0) gsap.set(floods, { opacity: 0 });
          const timeline = gsap.timeline({
            onComplete: () => {
              inkSpans.forEach((el) => {
                el.style.maskImage = "";
                el.style.webkitMaskImage = "";
              });
            },
          });
          inkTimeline = timeline;
          masks.forEach((mask, lineIndex) => {
            const lineStart = lineIndex * 0.14;
            mask
              .querySelectorAll<SVGGElement>(".home-hero-ink-bloom")
              .forEach((bloom) => {
                const { inkStart, inkEnd, inkX, inkY, inkDuration, inkDelay } =
                  bloom.dataset;
                const state = { scale: Number(inkStart), x: 0, y: 0 };
                const apply = () => {
                  bloom.setAttribute(
                    "transform",
                    `matrix(${state.scale} 0 0 ${state.scale} ${state.x} ${state.y})`,
                  );
                };
                apply();
                timeline.fromTo(
                  state,
                  { scale: Number(inkStart), x: 0, y: 0 },
                  {
                    scale: Number(inkEnd),
                    x: Number(inkX),
                    y: Number(inkY),
                    duration: Number(inkDuration),
                    ease: "power2.inOut",
                    onUpdate: apply,
                  },
                  lineStart + Number(inkDelay),
                );
              });
            const flood = mask.querySelector<SVGRectElement>(".home-hero-ink-flood");
            if (flood) {
              timeline.to(
                flood,
                { opacity: 1, duration: 0.32, ease: "power1.inOut" },
                lineStart + 0.94,
              );
            }
          });
        }

        copyChildren.forEach((el, index) => {
          animateWithTracking(el, rise, {
            duration: 700,
            delay: index === 0 ? 60 : 1030 + (index - 1) * 80,
            easing: EASE_HERO,
          });
        });
        root.querySelectorAll<HTMLElement>(".home-hero-copy ul li").forEach((el, index) => {
          animateWithTracking(
            el,
            [
              { opacity: 0, transform: "translateY(8px)" },
              { opacity: 1, transform: "translateY(0)" },
            ],
            { duration: 480, delay: 1200 + index * 70, easing: EASE_OUT },
          );
        });
        if (caption) {
          animateWithTracking(caption, rise, { duration: 700, delay: 1180, easing: EASE_HERO });
        }
      };

      const animateIntroChildren = (els: HTMLElement[]) => {
        const fresh = els.filter((el) => !animatedIntroChildren.has(el));
        fresh.forEach((el, index) => {
          animatedIntroChildren.add(el);
          animateWithTracking(
            el,
            [
              { opacity: 0, transform: "translateY(12px)" },
              { opacity: 1, transform: "translateY(0)" },
            ],
            { duration: 550, delay: index * 70, easing: EASE_OUT },
          );
        });
      };

      try {
        if (!scrollTriggerConfiguredRef.current) {
          ScrollTrigger.config({ ignoreMobileResize: true });
          scrollTriggerConfiguredRef.current = true;
        }
        document.documentElement.classList.remove("motion-fallback");

        ctx = gsap.context(() => {
          if (!reducedMotion) {
            playHero();

            animateIntroChildren(
              gsap.utils.toArray<HTMLElement>(".page-intro > *", root),
            );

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
            const hero = root.querySelector<HTMLElement>(".home-hero");
            ScrollTrigger.create({
              trigger: hero ?? undefined,
              start: hero ? "bottom 80px" : 24,
              end: "max",
              onToggle: (self) => header.toggleAttribute("data-scrolled", self.isActive),
            });
          }
        }, root);

        const ambientHero = root.querySelector<HTMLElement>(".home-hero");
        if (ambientHero) {
          heroObserver = new IntersectionObserver(
            ([entry]) => {
              ambientHero.toggleAttribute("data-ambient-paused", !entry.isIntersecting);
            },
            { threshold: 0 },
          );
          heroObserver.observe(ambientHero);
        }

        if (!reducedMotion) {
          mm = gsap.matchMedia();
          ctx.add(() => {
            const hero = root.querySelector<HTMLElement>(".home-hero");
            const heroBackground = root.querySelector<HTMLElement>(".home-hero-background");
            const heroCopy = root.querySelector<HTMLElement>(".home-hero-copy");
            if (hero && heroBackground && heroCopy) {
              gsap.to(heroBackground, {
                yPercent: 15,
                scale: 1.06,
                ease: "none",
                scrollTrigger: { trigger: hero, start: "top top", end: "bottom top", scrub: true },
              });
              gsap.to(heroCopy, {
                y: -45,
                opacity: 0,
                ease: "none",
                scrollTrigger: { trigger: hero, start: "top top", end: "bottom 25%", scrub: true },
              });
            }
          });

          mm.add("(min-width: 768px) and (hover: hover) and (pointer: fine)", () => {
            const hero = root.querySelector<HTMLElement>(".home-hero");
            if (!hero) return;
            let frame = 0;
            let targetX = 0;
            let targetY = 0;
            let currentX = 0;
            let currentY = 0;
            let running = false;

            const write = () => {
              hero.style.setProperty("--hero-parallax-x", `${currentX.toFixed(2)}px`);
              hero.style.setProperty("--hero-parallax-y", `${currentY.toFixed(2)}px`);
            };

            const tick = () => {
              currentX += (targetX - currentX) * 0.08;
              currentY += (targetY - currentY) * 0.08;
              if (Math.abs(targetX - currentX) < 0.05 && Math.abs(targetY - currentY) < 0.05) {
                currentX = targetX;
                currentY = targetY;
                write();
                running = false;
                frame = 0;
                return;
              }
              write();
              frame = requestAnimationFrame(tick);
            };

            const start = () => {
              if (running) return;
              running = true;
              frame = requestAnimationFrame(tick);
            };

            const onPointerMove = (event: PointerEvent) => {
              if (event.pointerType !== "mouse") return;
              const rect = hero.getBoundingClientRect();
              if (rect.width === 0 || rect.height === 0) return;
              targetX = ((event.clientX - rect.left) / rect.width - 0.5) * 10;
              targetY = ((event.clientY - rect.top) / rect.height - 0.5) * 8;
              start();
            };

            const onPointerLeave = () => {
              targetX = 0;
              targetY = 0;
              start();
            };

            hero.addEventListener("pointermove", onPointerMove);
            hero.addEventListener("pointerleave", onPointerLeave);
            return () => {
              cancelAnimationFrame(frame);
              running = false;
              hero.removeEventListener("pointermove", onPointerMove);
              hero.removeEventListener("pointerleave", onPointerLeave);
              hero.style.removeProperty("--hero-parallax-x");
              hero.style.removeProperty("--hero-parallax-y");
            };
          });

          root.querySelectorAll<HTMLElement>(".home-image-reveal").forEach((element, index) => {
            const trigger = ScrollTrigger.create({
              trigger: element,
              start: "top 85%",
              once: true,
              onEnter: () => {
                animateWithTracking(element, [
                  { clipPath: index % 2 ? "inset(0 0 0 100%)" : "inset(100% 0 0 0)" },
                  { clipPath: "inset(0 0 0 0)" },
                ], { duration: 1000, easing: EASE_HERO });
              },
            });
            extraTriggers.push(trigger);
          });
          root.querySelectorAll<HTMLElement>(".home-stagger").forEach((element) => {
            const trigger = ScrollTrigger.create({
              trigger: element,
              start: "top 85%",
              once: true,
              onEnter: () => animateIntroChildren(Array.from(element.children) as HTMLElement[]),
            });
            extraTriggers.push(trigger);
          });

          mm.add("(min-width: 1024px)", () => {
            if (!shouldPinHomeStory(window.innerWidth, reducedMotion)) return;
            const story = root.querySelector<HTMLElement>(".home-story-chapters");
            if (!story) return;
            const chapters = gsap.utils.toArray<HTMLElement>(".home-story-chapter", story);
            if (chapters.length < 2) return;
            story.classList.add("is-pinned");
            gsap.set(chapters.slice(1), { opacity: 0 });
            const timeline = gsap.timeline({
              scrollTrigger: {
                trigger: story,
                start: "center center",
                end: "+=180%",
                pin: true,
                scrub: 0.5,
                invalidateOnRefresh: true,
              },
            });
            chapters.slice(1).forEach((chapter, index) => {
              timeline.to(chapters[index], { opacity: 0, duration: 0.4 }, index)
                .fromTo(chapter, { opacity: 0, y: 20 }, { opacity: 1, y: 0, duration: 0.5 }, index);
            });
            return () => story.classList.remove("is-pinned");
          });
          mm.add("(min-width: 768px)", () => {
            const animations: Animation[] = [];
            gsap.utils.toArray<HTMLElement>(".parallax img", root).forEach((img) => {
              // The scrubbed transform lives in a WAAPI animation (GSAP
              // only drives its currentTime), keeping the inline style
              // attribute untouched; the crop stays on the CSS
              // independent scale property, which composes with it.
              const animation = img.animate(
                [
                  { transform: "translateY(-3%) scale(1, 1)" },
                  { transform: "translateY(3%) scale(1, 1)" },
                ],
                { duration: 1000, easing: "linear", fill: "both" },
              );
              animation.pause();
              animations.push(animation);
              waapiAnimations.push(animation);
              gsap.to(animation, {
                currentTime: 1000,
                ease: "none",
                scrollTrigger: {
                  trigger: img.parentElement ?? img,
                  start: "top bottom",
                  end: "bottom top",
                  scrub: 0.6,
                },
              });
            });
            return () => animations.forEach((animation) => animation.cancel());
          });

          // Suspense can stream .reveal elements in after this context exists.
          observer = new MutationObserver((mutations) => {
            try {
              const found: HTMLElement[] = [];
              const introFound: HTMLElement[] = [];
              for (const mutation of mutations) {
                for (const node of mutation.addedNodes) {
                  if (!(node instanceof HTMLElement)) continue;
                  if (node.classList.contains("reveal")) found.push(node);
                  node.querySelectorAll<HTMLElement>(".reveal").forEach((el) => found.push(el));
                  // A streamed segment can deliver its intro/hero nodes
                  // after setup already ran; animate those when they
                  // arrive instead of leaving them at the CSS hidden state.
                  if (node.classList.contains("page-intro")) {
                    Array.from(node.children).forEach((el) => {
                      if (el instanceof HTMLElement) introFound.push(el);
                    });
                  }
                  node
                    .querySelectorAll<HTMLElement>(".page-intro > *")
                    .forEach((el) => introFound.push(el));
                }
              }
              animateIntroChildren(introFound);
              playHero();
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

    // Safe to run synchronously, even mid-hydration: every DOM write in
    // setup is now attribute-free (WAAPI effects, ScrollTrigger state,
    // the header's data-scrolled toggle after layout commit), so nothing
    // can diverge from React's hydration compare.
    setup();

    return () => {
      cancelled = true;
      window.removeEventListener("scroll", onRevealScroll);
      setupFrameIds.forEach((id) => cancelAnimationFrame(id));
      observer?.disconnect();
      heroObserver?.disconnect();
      inkTimeline?.kill();
      root.querySelector<HTMLElement>(".home-hero")?.removeAttribute("data-ambient-paused");
      root.querySelectorAll<HTMLElement>(".home-hero-ink").forEach((el) => {
        el.style.maskImage = "";
        el.style.webkitMaskImage = "";
      });
      waapiAnimations.forEach((animation) => animation.cancel());
      extraTriggers.forEach((trigger) => trigger.kill());
      revealTweens.forEach((tween) => tween.kill());
      mm?.revert();
      ctx?.revert();
      header?.removeAttribute("data-scrolled");
    };
  }, [pathname, motionEpoch]);

  return null;
}
