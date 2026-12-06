# Immersive homepage redesign

## Goal and scope

Transform the existing Hành Trình homepage into an editorial travel experience inspired by `docs/admin/redesign.txt`. Preserve existing content, images, live featured tours, search, navigation, authentication, routes and booking behavior. Do not change unrelated pages or invent destinations, prices or business claims.

## Visual direction

Use the existing Vietnam landscape photography and forest, ivory and sage identity. The opening is a full-viewport image with a centered serif headline, restrained overlay, search and scroll cue. Follow it with generous editorial spacing, varied image proportions and a clear rhythm between light and dark sections. Reuse the existing display and body fonts to preserve the storefront identity.

## Structure and behavior

- Keep the homepage server-rendered and its existing live featured-tour loading and empty state.
- Overlay the shared header on the homepage hero only; transition to an opaque, readable sticky state after the hero. Keep account, mobile menu and links functional and maintain the existing header on other routes.
- Present the existing introductory, destination, experience, journal, trust and closing content as a continuous narrative. Preserve the existing search form and destinations.
- Provide a single desktop pinned story using existing destination images and descriptions. Scroll progress coordinates the image and text, with a natural release and no scroll trapping. On narrow screens and for reduced motion, present the same content in normal document flow.
- Apply the four required effects: restrained hero background parallax and separate foreground exit; varied reveals on selected large images; the pinned story; and short staggered heading and text entrances. Content remains visible if JavaScript or animation setup fails.
- Reuse the current GSAP/ScrollTrigger motion runtime rather than introducing another animation dependency. Scope triggers to the homepage, clean up on navigation and preference changes, avoid overlapping transforms, and refresh after layout changes. Respect reduced motion and avoid unnecessary scroll listeners.

## Accessibility and resilience

Maintain semantic headings, search labels, keyboard access, visible focus, readable contrast and functional navigation. Reserve image dimensions and use the existing image-loading strategy. Do not hide essential content behind animation. Ensure the layout does not overflow horizontally and that mobile scrolling remains native and usable.

## Verification

Run the frontend lint, TypeScript, Vitest and production build commands, reporting any pre-existing failures separately. Test actual scrolling in a browser at desktop and mobile sizes: individually verify hero parallax, image reveal, stagger and pinned story entry/progression/release; check navigation, search, featured tours and links; inspect image loading, console errors, horizontal overflow and reduced-motion behavior. Verify the shared header on at least one non-home route.
