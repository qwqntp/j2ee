import { beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("@/lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/api")>();
  return {
    ...actual,
    apiRequest: vi.fn(),
  };
});

import { ApiError, apiRequest } from "@/lib/api";
import { isSameAccount, messagesForAccount, sendSupportMessage, supportErrorMessage } from "./support-chat";

const apiRequestMock = vi.mocked(apiRequest);

describe("support chat api helper", () => {
  beforeEach(() => {
    apiRequestMock.mockReset();
  });

  it("posts the message to the support endpoint", async () => {
    const response = { answer: "Hello back", category: "OTHER", escalateToHuman: false };
    apiRequestMock.mockResolvedValue(response);

    await expect(sendSupportMessage("Hello")).resolves.toEqual(response);
    expect(apiRequestMock).toHaveBeenCalledWith("/api/support/chat", {
      method: "POST",
      body: { message: "Hello" },
      cache: "no-store",
    });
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
