import { describe, expect, it } from "vitest";
import { shouldEnableSmoothScroll } from "./config";

describe("shouldEnableSmoothScroll", () => {
  it("enables smooth scrolling on a fine pointer when motion is allowed", () => {
    expect(shouldEnableSmoothScroll({ reducedMotion: false, coarsePointer: false })).toBe(true);
  });

  it("disables smooth scrolling when the user prefers reduced motion", () => {
    expect(shouldEnableSmoothScroll({ reducedMotion: true, coarsePointer: false })).toBe(false);
  });

  it("disables smooth scrolling on touch-first devices", () => {
    expect(shouldEnableSmoothScroll({ reducedMotion: false, coarsePointer: true })).toBe(false);
  });
});
