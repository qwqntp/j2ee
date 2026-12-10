import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "./api";
import {
  describeVerifyError,
  isConsumedToken,
  MISSING_TOKEN_FAILURE,
  requestVerificationResend,
  TIMEOUT_FAILURE,
} from "./verify-email";

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("isConsumedToken", () => {
  it("treats a 400 as an already-used token", () => {
    expect(isConsumedToken(new ApiError(400, "Invalid or expired token"))).toBe(true);
  });

  it("does not treat other failures as an already-used token", () => {
    expect(isConsumedToken(new ApiError(500, "Server error"))).toBe(false);
    expect(isConsumedToken(new TypeError("fetch failed"))).toBe(false);
  });
});

describe("requestVerificationResend", () => {
  it("posts the trimmed email to the resend-verification endpoint", async () => {
    const fetchMock = vi.fn().mockResolvedValue(Response.json({
      success: true,
      message: "If the email exists, a verification link has been sent",
      data: null,
      timestamp: "2026-11-30T00:00:00",
    }));
    vi.stubGlobal("fetch", fetchMock);

    await expect(requestVerificationResend(" a@example.com ")).resolves.toBe("sent");

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toMatch(/\/api\/auth\/resend-verification$/);
    expect(init.method).toBe("POST");
    expect(init.credentials).toBe("include");
    expect(init.headers).not.toHaveProperty("Authorization");
    expect(JSON.parse(String(init.body))).toEqual({ email: "a@example.com" });
  });

  it("does not call the API without an email address", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);

    await expect(requestVerificationResend("   ")).resolves.toBe("missing-email");

    expect(fetchMock).not.toHaveBeenCalled();
  });
});

describe("describeVerifyError", () => {
  it("explains an expired or reused link and points at the profile", () => {
    const failure = describeVerifyError(new ApiError(400, "Invalid or expired token"));

    expect(failure.retryable).toBe(false);
    expect(failure.checkProfile).toBe(true);
    expect(failure.message).toMatch(/invalid, expired, or has already been used/i);
    expect(failure.message).toMatch(/profile/i);
  });

  it("offers a retry for timeouts, rate limits and server errors", () => {
    expect(describeVerifyError(new ApiError(504, "timeout"))).toEqual(TIMEOUT_FAILURE);
    expect(describeVerifyError(new ApiError(429, "slow down")).retryable).toBe(true);
    expect(describeVerifyError(new ApiError(500, "boom")).retryable).toBe(true);
    expect(describeVerifyError(new ApiError(503, "unavailable")).retryable).toBe(true);
  });

  it("offers a retry for network failures", () => {
    const failure = describeVerifyError(new TypeError("fetch failed"));

    expect(failure.retryable).toBe(true);
    expect(failure.checkProfile).toBe(false);
    expect(failure.message).toMatch(/could not reach/i);
  });

  it("falls back to the API message for other client errors", () => {
    const failure = describeVerifyError(new ApiError(403, "Not allowed"));

    expect(failure.message).toBe("Not allowed");
    expect(failure.retryable).toBe(false);
    expect(failure.checkProfile).toBe(true);
  });

  it("uses a clear missing-token message", () => {
    expect(MISSING_TOKEN_FAILURE.checkProfile).toBe(true);
    expect(MISSING_TOKEN_FAILURE.message).toMatch(/missing its token/i);
  });
});
