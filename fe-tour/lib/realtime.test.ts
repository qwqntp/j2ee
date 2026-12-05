import { describe, expect, it } from "vitest";
import { departureTopic, parseSeatChange } from "./realtime";

describe("departure realtime messages", () => {
  it("uses one channel topic per tour", () => {
    expect(departureTopic(42)).toBe("tour:42");
  });

  it("parses a valid seat change", () => {
    expect(parseSeatChange({
      tourId: 7,
      departureId: 11,
      seatsAvailable: 4,
      capacity: 12,
    })).toEqual({ tourId: 7, departureId: 11, seatsAvailable: 4, capacity: 12 });
  });

  it("clamps a seat count to capacity", () => {
    const change = parseSeatChange({
      tourId: 7,
      departureId: 11,
      seatsAvailable: 99,
      capacity: 12,
    });
    expect(change?.seatsAvailable).toBe(12);
  });

  it.each([
    null,
    "not an object",
    { tourId: 0, departureId: 1, seatsAvailable: 1, capacity: 2 },
    { tourId: 1, departureId: 1, seatsAvailable: -1, capacity: 2 },
    { tourId: 1, departureId: 1, seatsAvailable: "3", capacity: 2 },
    { tourId: 1, departureId: 1, seatsAvailable: 1 },
  ])("rejects malformed payload %#", (payload) => {
    expect(parseSeatChange(payload)).toBeNull();
  });
});
