import { describe, expect, it } from "vitest";
import { ApiError } from "./api";
import { isTourNotFoundError } from "./tour-detail";

describe("tour detail not-found detection", () => {
  it("matches a structured 404 ApiError", () => {
    expect(isTourNotFoundError(new ApiError(404, "Tour not found"))).toBe(true);
  });

  it("matches a cache-deserialized error that lost its status but kept the message", () => {
    expect(isTourNotFoundError(new Error("Tour not found"))).toBe(true);
    expect(isTourNotFoundError({ name: "ApiError", message: "Resource not found" })).toBe(true);
    expect(isTourNotFoundError({ status: 404 })).toBe(true);
  });

  it("does not mask other failures as not-found", () => {
    expect(isTourNotFoundError(new ApiError(500, "boom"))).toBe(false);
    expect(isTourNotFoundError(new ApiError(503, "The booking service took too long to respond."))).toBe(false);
    expect(isTourNotFoundError(new Error("fetch failed"))).toBe(false);
    expect(isTourNotFoundError(null)).toBe(false);
    expect(isTourNotFoundError(undefined)).toBe(false);
    expect(isTourNotFoundError("Tour not found")).toBe(false);
  });
});
