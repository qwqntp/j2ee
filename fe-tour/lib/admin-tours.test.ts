import { describe, expect, it } from "vitest";
import { buildAdminTourListQuery } from "./admin-tours";

describe("buildAdminTourListQuery", () => {
  it("includes page and size only when no filters are set", () => {
    expect(buildAdminTourListQuery(0, 10, {})).toBe("page=0&size=10");
    expect(buildAdminTourListQuery(0, 10, { q: "  ", status: "", sort: "newest" })).toBe("page=0&size=10&sort=newest");
  });

  it("trims and encodes the keyword and passes status and sort", () => {
    expect(buildAdminTourListQuery(2, 10, { q: " Hạ Long ", status: "OPEN", sort: "nameAsc" }))
      .toBe("page=2&size=10&q=H%E1%BA%A1+Long&status=OPEN&sort=nameAsc");
  });
});
