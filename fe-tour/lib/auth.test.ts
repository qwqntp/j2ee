import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Account, AuthSession } from "./types";

const api = vi.hoisted(() => ({
  login: vi.fn(),
  register: vi.fn(),
  logout: vi.fn(),
  refresh: vi.fn(),
  getMe: vi.fn(),
  googleSignIn: vi.fn(),
}));

vi.mock("./api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./api")>();
  return {
    ...actual,
    login: api.login,
    register: api.register,
    logout: api.logout,
    refresh: api.refresh,
    getMe: api.getMe,
    googleSignIn: api.googleSignIn,
  };
});

const account: Account = {
  id: 1,
  username: "lan",
  email: "lan@example.com",
  emailVerified: 0,
  status: 1,
  roleId: 2,
  roleName: "CUSTOMER",
  createdAt: null,
  updatedAt: null,
};

const session: AuthSession = { accessToken: "", csrfToken: "csrf-token", account };

function installBrowser() {
  const data = new Map<string, string>();
  vi.stubGlobal("window", {
    localStorage: {
      getItem: (key: string) => data.get(key) ?? null,
      setItem: (key: string, value: string) => {
        data.set(key, value);
      },
      removeItem: (key: string) => {
        data.delete(key);
      },
    },
    addEventListener: vi.fn(),
  });
  return data;
}

function seedSession(data: Map<string, string>, value: AuthSession): void {
  data.set("tour_csrf_token", value.csrfToken);
  data.set("tour_account", JSON.stringify(value.account));
}

beforeEach(() => {
  vi.resetModules();
  vi.clearAllMocks();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("auth session", () => {
  it("stores the session returned by signIn", async () => {
    installBrowser();
    api.login.mockResolvedValue(session);
    const auth = await import("./auth");

    await auth.signIn({ username: "lan", password: "secret" });

    expect(auth.getStoredSession()).toEqual(session);
  });

  it("never stores the backend access token from an auth response", async () => {
    const data = installBrowser();
    api.login.mockResolvedValue({ ...session, accessToken: "raw-jwt", csrfToken: "rotated-csrf" });
    const auth = await import("./auth");

    const signedIn = await auth.signIn({ username: "lan", password: "secret" });

    expect(data.has("tour_access_token")).toBe(false);
    expect(data.get("tour_csrf_token")).toBe("rotated-csrf");
    expect(signedIn.accessToken).toBe("");
    expect(auth.getStoredSession()).toEqual({ ...session, csrfToken: "rotated-csrf" });
  });

  it("stores the session returned by a Google sign-in", async () => {
    const data = installBrowser();
    api.googleSignIn.mockResolvedValue(session);
    const auth = await import("./auth");

    await auth.signInWithGoogle("google-credential");

    expect(api.googleSignIn).toHaveBeenCalledWith("google-credential");
    expect(data.get("tour_csrf_token")).toBe(session.csrfToken);
    expect(auth.getStoredSession()).toEqual(session);
  });

  it("clears the local session even when logout fails", async () => {
    const data = installBrowser();
    seedSession(data, session);
    api.logout.mockRejectedValue(new Error("offline"));
    const auth = await import("./auth");

    await expect(auth.signOut()).rejects.toThrow("offline");
    expect(api.logout).toHaveBeenCalledWith();
    expect(auth.getStoredSession()).toBeNull();
  });

  it("refreshes the stored account without sending a token to /api/auth/me", async () => {
    const data = installBrowser();
    seedSession(data, session);
    api.getMe.mockResolvedValue({ ...account, username: "lan-renamed" });
    const auth = await import("./auth");

    const current = await auth.ensureSession();

    expect(api.getMe).toHaveBeenCalledWith();
    expect(current?.account.username).toBe("lan-renamed");
    expect(auth.getStoredSession()?.account.username).toBe("lan-renamed");
    expect(auth.getStoredSession()?.csrfToken).toBe(session.csrfToken);
  });

  it("does not overwrite a newer CSRF token when another tab rotates during /me", async () => {
    const data = installBrowser();
    seedSession(data, session);
    let resolveMe: (value: Account) => void = () => {};
    api.getMe.mockReturnValue(new Promise<Account>((resolve) => { resolveMe = resolve; }));
    const auth = await import("./auth");

    const pending = auth.ensureSession();
    data.set("tour_csrf_token", "rotated-in-other-tab");
    resolveMe(account);
    await pending;

    expect(data.get("tour_csrf_token")).toBe("rotated-in-other-tab");
  });

  it("does not restore a session cleared by another tab during /me", async () => {
    const data = installBrowser();
    seedSession(data, session);
    let resolveMe: (value: Account) => void = () => {};
    api.getMe.mockReturnValue(new Promise<Account>((resolve) => { resolveMe = resolve; }));
    const auth = await import("./auth");

    const pending = auth.ensureSession();
    data.delete("tour_account");
    data.delete("tour_csrf_token");
    resolveMe(account);

    expect(await pending).toBeNull();
    expect(data.has("tour_account")).toBe(false);
    expect(data.has("tour_csrf_token")).toBe(false);
  });

  it("still refreshes once on a 401 from /api/auth/me and stores the rotated CSRF token", async () => {
    const data = installBrowser();
    seedSession(data, { ...session, csrfToken: "old-csrf" });
    const { ApiError } = await import("./api");
    api.getMe.mockRejectedValue(new ApiError(401, "expired"));
    api.refresh.mockResolvedValue({ ...session, csrfToken: "rotated-csrf" });
    const auth = await import("./auth");

    const current = await auth.ensureSession();

    expect(api.refresh).toHaveBeenCalledTimes(1);
    expect(current?.csrfToken).toBe("rotated-csrf");
    expect(current?.accessToken).toBe("");
    expect(data.get("tour_csrf_token")).toBe("rotated-csrf");
  });

  it("clears the session when refresh is rejected by CSRF (403)", async () => {
    const data = installBrowser();
    seedSession(data, session);
    const { ApiError } = await import("./api");
    api.getMe.mockRejectedValue(new ApiError(401, "expired"));
    api.refresh.mockRejectedValue(new ApiError(403, "CSRF token mismatch"));
    const auth = await import("./auth");

    const current = await auth.ensureSession();

    expect(current).toBeNull();
    expect(auth.getStoredSession()).toBeNull();
    expect(data.has("tour_csrf_token")).toBe(false);
  });

  it("rotates an expired session cookie only once across simultaneous session checks", async () => {
    const data = installBrowser();
    seedSession(data, { ...session, csrfToken: "old-csrf" });
    const { ApiError } = await import("./api");
    api.getMe.mockRejectedValue(new ApiError(401, "expired"));
    api.refresh.mockResolvedValueOnce({ ...session, csrfToken: "rotated-csrf" })
      .mockRejectedValueOnce(new ApiError(401, "refresh reuse detected"));
    const auth = await import("./auth");

    const [header, paymentReturn] = await Promise.all([auth.ensureSession(), auth.ensureSession()]);
    expect(header?.csrfToken).toBe("rotated-csrf");
    expect(paymentReturn?.csrfToken).toBe("rotated-csrf");
    expect(api.refresh).toHaveBeenCalledTimes(1);
  });

  it("keeps the cached session when the auth service is unreachable", async () => {
    const data = installBrowser();
    seedSession(data, session);
    api.getMe.mockRejectedValue(new TypeError("fetch failed"));
    const auth = await import("./auth");

    const current = await auth.ensureSession();

    expect(current).toEqual(session);
    expect(auth.getStoredSession()).toEqual(session);
    expect(api.refresh).not.toHaveBeenCalled();
  });

  it("clears the session when both the access cookie and refresh cookie are rejected", async () => {
    const data = installBrowser();
    seedSession(data, session);
    const { ApiError } = await import("./api");
    api.getMe.mockRejectedValue(new ApiError(401, "expired"));
    api.refresh.mockRejectedValue(new ApiError(401, "invalid refresh"));
    const auth = await import("./auth");

    const current = await auth.ensureSession();

    expect(current).toBeNull();
    expect(auth.getStoredSession()).toBeNull();
    expect(data.has("tour_csrf_token")).toBe(false);
  });

  it("does not restore the previous account when an old session check finishes late", async () => {
    const data = installBrowser();
    seedSession(data, session);
    let resolveMe: (value: Account) => void = () => {};
    api.getMe.mockReturnValue(new Promise<Account>((resolve) => { resolveMe = resolve; }));
    const auth = await import("./auth");

    const pending = auth.ensureSession();
    const otherAccount: Account = { ...account, id: 2, username: "bao" };
    auth.clearSession();
    auth.saveSession({ accessToken: "", csrfToken: "other-csrf", account: otherAccount });

    resolveMe(account);
    const current = await pending;

    expect(current?.account.id).toBe(2);
    expect(auth.getStoredSession()).toEqual({ accessToken: "", csrfToken: "other-csrf", account: otherAccount });
  });

  it("starts a fresh check for the new account after a switch", async () => {
    const data = installBrowser();
    seedSession(data, session);
    let resolveFirst: (value: Account) => void = () => {};
    api.getMe
      .mockReturnValueOnce(new Promise<Account>((resolve) => { resolveFirst = resolve; }))
      .mockResolvedValue({ ...account, id: 2, username: "bao" });
    const auth = await import("./auth");

    const first = auth.ensureSession();
    const otherAccount: Account = { ...account, id: 2, username: "bao" };
    auth.clearSession();
    auth.saveSession({ accessToken: "", csrfToken: "other-csrf", account: otherAccount });

    const second = await auth.ensureSession();
    resolveFirst(account);
    await first;

    expect(second?.account.id).toBe(2);
    expect(api.getMe).toHaveBeenCalledWith();
  });

  it("ignores a legacy localStorage session that has no CSRF token", async () => {
    const data = installBrowser();
    data.set("tour_access_token", "legacy-bearer");
    data.set("tour_account", JSON.stringify(account));
    const auth = await import("./auth");

    expect(auth.getStoredSession()).toBeNull();
    expect(data.get("tour_access_token")).toBe("legacy-bearer");
  });

  it("reuses a freshly validated session instead of calling /me again", async () => {
    const data = installBrowser();
    seedSession(data, session);
    api.getMe.mockResolvedValue(account);
    const auth = await import("./auth");

    const first = await auth.ensureSession();
    const second = await auth.ensureSession();

    expect(api.getMe).toHaveBeenCalledTimes(1);
    expect(second?.account.username).toBe(first?.account.username);
  });

  it("revalidates after the freshness window expires", async () => {
    const data = installBrowser();
    seedSession(data, session);
    api.getMe.mockResolvedValue(account);
    const auth = await import("./auth");
    let now = 1_800_000_000_000;
    const nowSpy = vi.spyOn(Date, "now").mockImplementation(() => now);
    try {
      await auth.ensureSession();
      now += 61_000;
      await auth.ensureSession();
    } finally {
      nowSpy.mockRestore();
    }

    expect(api.getMe).toHaveBeenCalledTimes(2);
  });

  it("does not reuse freshness after a transient /me failure", async () => {
    const data = installBrowser();
    seedSession(data, session);
    const { ApiError } = await import("./api");
    api.getMe.mockRejectedValueOnce(new ApiError(500, "boom")).mockResolvedValue(account);
    const auth = await import("./auth");

    const first = await auth.ensureSession();
    const second = await auth.ensureSession();

    expect(first).toEqual(session);
    expect(api.getMe).toHaveBeenCalledTimes(2);
    expect(second?.account.username).toBe("lan");
  });

  it("treats a just-completed sign-in as validated", async () => {
    installBrowser();
    api.login.mockResolvedValue(session);
    const auth = await import("./auth");

    await auth.signIn({ username: "lan", password: "secret" });
    const current = await auth.ensureSession();

    expect(api.getMe).not.toHaveBeenCalled();
    expect(current?.account.username).toBe("lan");
  });

  it("revalidates when the stored account changes in another tab", async () => {
    const data = installBrowser();
    seedSession(data, session);
    api.getMe.mockResolvedValue(account);
    const auth = await import("./auth");
    await auth.ensureSession();

    const otherAccount: Account = { ...account, id: 2, username: "bao" };
    data.set("tour_account", JSON.stringify(otherAccount));
    data.set("tour_csrf_token", "other-csrf");
    const storageListener = (window.addEventListener as unknown as { mock: { calls: Array<[string, (event: { key: string }) => void]> } }).mock.calls.find(([type]) => type === "storage")?.[1];
    storageListener?.({ key: "tour_account" });
    api.getMe.mockResolvedValue(otherAccount);

    const current = await auth.ensureSession();

    expect(api.getMe).toHaveBeenCalledTimes(2);
    expect(current?.account.id).toBe(2);
  });
});

