import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, verifyEmailChange } from "./api";
import { confirmEmailChange, describeEmailChangeVerificationError } from "./email-change-verification";
import { EmailChangeVerificationView } from "../components/email-change-verification-view";

afterEach(() => vi.unstubAllGlobals());

describe("email change confirmation", () => {
  it("integrates verification API success with sign-out and toast", async () => {
    const fetchMock = vi.fn().mockResolvedValue(Response.json({ success: true, data: null }));
    vi.stubGlobal("fetch", fetchMock);
    const signOut = vi.fn().mockResolvedValue(undefined);
    const toast = vi.fn();
    const result = await confirmEmailChange("one-time-token", {
      verify: verifyEmailChange, signOut, clearSession: vi.fn(), toast,
    });
    expect(result.kind).toBe("success");
    expect(fetchMock.mock.calls[0][0]).toMatch(/\/api\/auth\/email-change\/verify$/);
    expect(signOut).toHaveBeenCalledOnce();
    expect(toast).toHaveBeenCalledOnce();
  });

  it("verifies once, signs out, and publishes a success toast", async () => {
    const events: string[] = [];
    const result = await confirmEmailChange(" token ", {
      verify: async (token) => { events.push(`verify:${token}`); },
      signOut: async () => { events.push("signout"); },
      clearSession: () => { events.push("clear"); },
      toast: () => { events.push("toast"); },
    });
    expect(result.kind).toBe("success");
    expect(events).toEqual(["verify:token", "signout", "toast"]);
  });

  it("does not sign out or toast for an invalid or missing token", async () => {
    const signOut = vi.fn();
    const toast = vi.fn();
    const verify = vi.fn().mockRejectedValue(new ApiError(400, "invalid"));
    const actions = { verify, signOut, toast, clearSession: vi.fn() };
    expect((await confirmEmailChange(" ", actions)).kind).toBe("error");
    const invalid = await confirmEmailChange("bad", actions);
    expect(invalid.kind).toBe("error");
    expect(signOut).not.toHaveBeenCalled();
    expect(toast).not.toHaveBeenCalled();
    expect(verify).toHaveBeenCalledTimes(1);
  });

  it("clears local session even when remote logout fails after confirmation", async () => {
    const clearSession = vi.fn();
    const toast = vi.fn();
    const result = await confirmEmailChange("token", {
      verify: async () => {}, signOut: async () => { throw new Error("offline"); },
      clearSession, toast,
    });
    expect(result.kind).toBe("success");
    expect(clearSession).toHaveBeenCalledOnce();
    expect(toast).toHaveBeenCalledOnce();
  });

  it("explains invalid links without echoing backend details and distinguishes retryable failures", () => {
    const invalid = describeEmailChangeVerificationError(new ApiError(400, "sensitive details"));
    expect(invalid.message).toMatch(/invalid, expired, or.*used/i);
    expect(invalid.message).not.toContain("sensitive details");
    expect(invalid.retryable).toBe(false);
    expect(describeEmailChangeVerificationError(new ApiError(429, "rate limit")).retryable).toBe(true);
    expect(describeEmailChangeVerificationError(new Error("network")).retryable).toBe(true);
  });

  it("presents dedicated success and error states without registration verification copy", () => {
    const success = renderToStaticMarkup(<EmailChangeVerificationView state={{ kind: "success" }} onRetry={() => {}} />);
    expect(success).toContain("Email address changed");
    expect(success).toContain('href="/login"');
    const failure = renderToStaticMarkup(<EmailChangeVerificationView state={{
      kind: "error", message: "Link expired", retryable: false,
    }} onRetry={() => {}} />);
    expect(failure).toContain("Link expired");
    expect(failure).toContain('role="alert"');
    expect(failure).not.toContain("Try again");
  });
});
