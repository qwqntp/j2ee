import { describe, expect, it } from "vitest";
import { parseTourCacheTags, tourCacheTags } from "./tour-cache";

describe("tour cache tags", () => {
  it("invalidates the cached catalogue and the edited tour detail", () => {
    expect(tourCacheTags(7)).toEqual(["tours", "tour-7"]);
  });

  it("invalidates only the catalogue when the new tour id is not known yet", () => {
    expect(tourCacheTags(null)).toEqual(["tours"]);
  });

  it("accepts only a valid optional tourId in a revalidation request", () => {
    expect(parseTourCacheTags({})).toEqual(["tours"]);
    expect(parseTourCacheTags({ tourId: 7 })).toEqual(["tours", "tour-7"]);
    for (const bad of [{ tourId: 0 }, { tourId: -1 }, { tourId: 1.5 }, { tourId: "tours" }, null]) {
      expect(parseTourCacheTags(bad)).toBeNull();
    }
  });
});
