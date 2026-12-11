import { describe, expect, it } from "vitest";
import { destinationFilterLabel } from "../components/tour-filters";
import type { TourDestinationOption } from "./types";

const destinations: TourDestinationOption[] = [
  { id: 2, name: "Hue" },
  { id: 5, name: "Ha Long" },
];

describe("destination filter chip label", () => {
  it("shows the destination name for a known id", () => {
    expect(destinationFilterLabel(destinations, "5")).toBe("Ha Long");
  });

  it("shows a readable fallback instead of the raw id for an invalid id", () => {
    expect(destinationFilterLabel(destinations, "999999")).toBe("Unknown destination");
    expect(destinationFilterLabel([], "999999")).toBe("Unknown destination");
  });

  it("is empty when no destination filter is active", () => {
    expect(destinationFilterLabel(destinations, "")).toBe("");
  });
});
