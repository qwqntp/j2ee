import { afterEach, describe, expect, it, vi } from "vitest";
import { cancelEmailChange, requestEmailChange, requestEmailChangeProof, resendEmailChange, verifyEmailChange } from "./api";

afterEach(() => vi.unstubAllGlobals());

describe("email change API contract", () => {
  it("returns authoritative pending state with one request per action", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json({ success: true, data: { pendingEmail: "new@example.com" } }))
      .mockResolvedValueOnce(Response.json({ success: true, data: { pendingEmail: "other@example.com" } }))
      .mockResolvedValueOnce(Response.json({ success: true, data: { pendingEmail: null } }));
    vi.stubGlobal("fetch", fetchMock);
    expect(await requestEmailChange({ newEmail: "new@example.com", currentPassword: "secret" })).toEqual({ pendingEmail: "new@example.com" });
    expect(await resendEmailChange()).toEqual({ pendingEmail: "other@example.com" });
    expect(await cancelEmailChange()).toEqual({ pendingEmail: null });
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });
  it("does not refresh an unrelated session after public verification is rejected", async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(Response.json({
      success: false, message: "invalid", data: null,
    }, { status: 401 })));
    vi.stubGlobal("fetch", fetchMock);
    await expect(verifyEmailChange("bad")).rejects.toMatchObject({ status: 401 });
    expect(fetchMock).toHaveBeenCalledOnce();
  });

  it("sends the authenticated actions and public verification with the specified bodies", async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(Response.json({ success: true, message: "ok", data: { pendingEmail: null } })));
    vi.stubGlobal("fetch", fetchMock);
    await requestEmailChangeProof();
    await requestEmailChange({ newEmail: "new@example.com", currentPassword: "secret" });
    await requestEmailChange({ newEmail: "new@example.com", emailProof: "proof" });
    await resendEmailChange();
    await cancelEmailChange();
    await verifyEmailChange("token");
    const expected = [
      ["/api/auth/email-change/reauth", undefined],
      ["/api/auth/email-change", { newEmail: "new@example.com", currentPassword: "secret" }],
      ["/api/auth/email-change", { newEmail: "new@example.com", emailProof: "proof" }],
      ["/api/auth/email-change/resend", undefined],
      ["/api/auth/email-change/cancel", undefined],
      ["/api/auth/email-change/verify", { token: "token" }],
    ] as const;
    expect(fetchMock).toHaveBeenCalledTimes(expected.length);
    expected.forEach(([path, body], index) => {
      const [url, init] = fetchMock.mock.calls[index] as [string, RequestInit];
      expect(url).toMatch(new RegExp(`${path}$`));
      expect(init.method).toBe("POST");
      expect(init.credentials).toBe("include");
      expect(init.body === undefined ? undefined : JSON.parse(String(init.body))).toEqual(body);
    });
  });
});
