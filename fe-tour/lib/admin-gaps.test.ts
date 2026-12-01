import { describe, expect, it } from "vitest";
import { buildAdminRatingsQuery } from "./api";
import { datePresetRange } from "./admin-stats";

describe("admin rating filters", () => {
  it("sends status and tour filters together with paging", () => {
    expect(buildAdminRatingsQuery(2, 20, { status: "APPROVED", tourId: 7 }))
      .toBe("?page=2&size=20&status=APPROVED&tourId=7");
  });

  it("omits unset filters", () => {
    expect(buildAdminRatingsQuery(0, 10)).toBe("?page=0&size=10");
  });
});

describe("dashboard date presets", () => {
  it("maps a day count to an inclusive-from window ending today", () => {
    expect(datePresetRange(30, new Date("2026-12-01T10:00:00Z")))
      .toEqual({ from: "2026-11-02", to: "2026-12-01" });
    expect(datePresetRange(7, new Date("2026-12-01T10:00:00Z")))
      .toEqual({ from: "2026-11-25", to: "2026-12-01" });
  });
});
