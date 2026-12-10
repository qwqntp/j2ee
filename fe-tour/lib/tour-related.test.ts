import { describe, expect, it } from "vitest";
import { toTourRelationIds } from "./tour-related";

describe("tour related-record selectors", () => {
  it("turns selected options into TourInput IDs", () => {
    expect(toTourRelationIds({
      accommodationId: 3,
      tourGuideId: 4,
      promotionId: 5,
      destinationIds: [7, 8],
      vehicleIds: [9],
    })).toEqual({
      accommodationId: 3,
      tourGuideId: 4,
      promotionId: 5,
      destinationIds: [7, 8],
      vehicleIds: [9],
    });
  });

  it("omits unselected single relations", () => {
    expect(toTourRelationIds({
      accommodationId: null,
      tourGuideId: null,
      promotionId: null,
      destinationIds: [],
      vehicleIds: [],
    })).toEqual({
      accommodationId: undefined,
      tourGuideId: undefined,
      promotionId: undefined,
      destinationIds: [],
      vehicleIds: [],
    });
  });
});
