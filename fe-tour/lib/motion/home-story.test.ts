import { describe, expect, it } from "vitest";
import { shouldPinHomeStory } from "./home-story";

describe("homepage story motion", () => {
  it("pins only on wide screens when reduced motion is not requested", () => {
    expect(shouldPinHomeStory(1440, false)).toBe(true);
    expect(shouldPinHomeStory(1023, false)).toBe(false);
    expect(shouldPinHomeStory(1440, true)).toBe(false);
  });
});
