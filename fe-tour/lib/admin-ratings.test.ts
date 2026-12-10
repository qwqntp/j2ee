import { describe, expect, it } from "vitest";
import { adminRatingsPageAfterDelete } from "./admin-ratings";

describe("admin ratings page after delete", () => {
  it("stays on the page when rows remain", () => {
    expect(adminRatingsPageAfterDelete(2, 3)).toBe(2);
  });

  it("steps back when the last row of a later page is deleted", () => {
    expect(adminRatingsPageAfterDelete(2, 1)).toBe(1);
    expect(adminRatingsPageAfterDelete(3, 0)).toBe(2);
  });

  it("never goes below the first page", () => {
    expect(adminRatingsPageAfterDelete(0, 1)).toBe(0);
    expect(adminRatingsPageAfterDelete(0, 0)).toBe(0);
  });
});
