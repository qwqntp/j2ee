# Immersive Homepage Implementation Plan

> **For agentic workers:** Use executing-plans to implement this plan task-by-task.

**Goal:** Deliver the approved cinematic homepage while preserving existing functionality.

**Architecture:** Keep the server-rendered homepage and shared public layout. Extend the existing motion runtime with homepage-scoped effects and use CSS for the responsive presentation.

**Tech Stack:** Next.js 16, React 19, TypeScript, GSAP ScrollTrigger, CSS, Vitest.

**Spec:** `docs/superpowers/specs/2026-12-06-homepage-immersive-redesign.md`

## Global Constraints

Preserve existing content, routes, search, authentication and live tour data. Use existing imagery and dependencies. All essential content remains available without JavaScript and under reduced motion. No mobile pinning or horizontal overflow.

## Review Focus

- Empty featured-tour results retain their current empty state.
- Reduced motion exposes all story content without pinning.
- Navigating away removes homepage motion and restores the regular header.
- Mobile navigation and search remain operable.
- Scrolling backward and past the pinned story releases normally.

### Task 1: Homepage structure and navigation

**Files:** `fe-tour/app/(public)/page.tsx`, `fe-tour/components/site-header.tsx`, `fe-tour/app/globals.css`, `fe-tour/lib/homepage-redesign.test.ts`

- [ ] Add tests covering search action and field, featured-tour loading and empty state, story content and homepage-only navigation styling.
- [ ] Run the tests and confirm the new requirements fail.
- [ ] Add editorial introduction, accessible story markup based on existing destinations, hero structure and homepage-only header state; preserve existing sections and links.
- [ ] Implement responsive layout and confirm tests pass.

### Task 2: Cinematic motion

**Files:** `fe-tour/components/motion/public-motion.tsx`, `fe-tour/app/globals.css`, `fe-tour/lib/homepage-redesign.test.ts`

- [ ] Add tests for the four motion hooks and reduced-motion/mobile fallback.
- [ ] Confirm the new tests fail before implementation.
- [ ] Implement scoped hero parallax, selected image reveals, text stagger and desktop pinned story using the existing GSAP runtime; clean up on route and preference changes.
- [ ] Run focused tests, lint and typecheck.

### Task 3: End-to-end verification

**Files:** no additional files expected.

- [ ] Run `npm test` and `npm run build`; report any failures accurately.
- [ ] In a real browser, scroll through desktop and mobile, verify each signature effect and release, navigation, search, image loading, reduced motion and non-home header.
- [ ] Review the diff for unrelated changes and accessibility regressions.
