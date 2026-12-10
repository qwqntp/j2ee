import { beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("@/lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/api")>();
  return {
    ...actual,
    apiRequest: vi.fn(),
  };
});

vi.mock("@/lib/auth", () => ({
  ensureSession: vi.fn(),
}));

import { ApiError, apiRequest } from "@/lib/api";
import { ensureSession } from "@/lib/auth";
import { isSameAccount, messagesForAccount, sendSupportMessage, supportErrorMessage } from "./support-chat";

const apiRequestMock = vi.mocked(apiRequest);
const ensureSessionMock = vi.mocked(ensureSession);

describe("support chat api helper", () => {
  beforeEach(() => {
    apiRequestMock.mockReset();
    ensureSessionMock.mockReset();
  });

  it("posts the message to the support endpoint", async () => {
    const response = { answer: "Hello back", category: "OTHER", escalateToHuman: false };
    apiRequestMock.mockResolvedValue(response);

    await expect(sendSupportMessage("Hello", 7)).resolves.toEqual(response);
    expect(apiRequestMock).toHaveBeenCalledWith("/api/support/chat", {
      method: "POST",
      body: { message: "Hello" },
      cache: "no-store",
    });
  });

  it("refreshes the session once and retries when the access cookie expired", async () => {
    const response = { answer: "Hello back", category: "OTHER", escalateToHuman: false };
    apiRequestMock
      .mockRejectedValueOnce(new ApiError(401, "Authentication required"))
      .mockResolvedValueOnce(response);
    ensureSessionMock.mockResolvedValue({ account: { id: 7 } } as never);

    await expect(sendSupportMessage("Hello", 7)).resolves.toEqual(response);

    expect(ensureSessionMock).toHaveBeenCalledTimes(1);
    expect(apiRequestMock).toHaveBeenCalledTimes(2);
  });

  it("does not retry when the refresh restores no session", async () => {
    apiRequestMock.mockRejectedValue(new ApiError(401, "Authentication required"));
    ensureSessionMock.mockResolvedValue(null);

    await expect(sendSupportMessage("Hello", 7)).rejects.toMatchObject({ status: 401 });
    expect(apiRequestMock).toHaveBeenCalledTimes(1);
  });

  it("does not retry under a different account", async () => {
    apiRequestMock.mockRejectedValue(new ApiError(401, "Authentication required"));
    ensureSessionMock.mockResolvedValue({ account: { id: 8 } } as never);

    await expect(sendSupportMessage("Hello", 7)).rejects.toMatchObject({ status: 401 });
    expect(apiRequestMock).toHaveBeenCalledTimes(1);
  });

  it("does not refresh or retry non-401 failures", async () => {
    apiRequestMock.mockRejectedValue(new ApiError(429, "Too many", 12));

    await expect(sendSupportMessage("Hello", 7)).rejects.toMatchObject({ status: 429 });
    expect(ensureSessionMock).not.toHaveBeenCalled();
    expect(apiRequestMock).toHaveBeenCalledTimes(1);
  });

  it("maps 401, 403 and 429 to clear copy", () => {
    expect(supportErrorMessage(new ApiError(401, "unauthorized"))).toContain("sign in");
    expect(supportErrorMessage(new ApiError(403, "forbidden"))).toContain("customer accounts");
    expect(supportErrorMessage(new ApiError(429, "too many", 12))).toContain("12s");
  });

  it("hides unknown failures behind a generic message", () => {
    const message = supportErrorMessage(new Error("secret stack trace"));
    expect(message).not.toContain("secret");
    expect(message).toBe("Support chat is unavailable right now. Please try again.");
  });
});

describe("account guards", () => {
  const msgs = [
    { role: "user" as const, text: "hi from 7", accountId: 7 },
    { role: "assistant" as const, text: "reply 7", accountId: 7 },
    { role: "user" as const, text: "hi from 8", accountId: 8 },
  ];

  it("hides messages after a switch to another account and shows them again for the owner", () => {
    expect(messagesForAccount(msgs, 8)).toEqual([msgs[2]]);
    expect(messagesForAccount(msgs, 7)).toEqual([msgs[0], msgs[1]]);
    expect(messagesForAccount(msgs, null)).toEqual([]);
  });

  it("discards a response submitted for account 7 when the current account is 8", () => {
    expect(isSameAccount(8, 7)).toBe(false);
    expect(isSameAccount(7, 7)).toBe(true);
  });
});
