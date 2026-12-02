import { afterEach, describe, expect, it, vi } from "vitest";
import { REVALIDATION_TIMEOUT_MS, revalidateAfterMutation } from "./revalidate-tour-cache";

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("revalidateAfterMutation", () => {
  it("awaits the server route and forwards the bearer token", async () => {
    let resolveFetch: (() => void) | undefined;
    const fetchMock = vi.fn(() => new Promise<Response>((resolve) => {
      resolveFetch = () => resolve(new Response(null, { status: 200 }));
    }));
    vi.stubGlobal("fetch", fetchMock);

    const pending = revalidateAfterMutation("local-storage-token");
    expect(resolveFetch).toBeDefined();
    resolveFetch?.();
    await pending;

    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("/api/revalidate");
    expect(init.method).toBe("POST");
    expect(init.headers).toMatchObject({ Authorization: "Bearer local-storage-token" });
    expect(JSON.parse(init.body as string)).toEqual({ tourId: null });
  });

  it("logs instead of rejecting when revalidation is unreachable", async () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {});
    vi.stubGlobal("fetch", vi.fn(() => Promise.reject(new Error("offline"))));

    await expect(revalidateAfterMutation("token")).resolves.toBeUndefined();
    expect(warn).toHaveBeenCalledOnce();
  });

  it("logs a rejected authorization without throwing", async () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {});
    vi.stubGlobal("fetch", vi.fn(() => Promise.resolve(new Response(null, { status: 403 }))));

    await expect(revalidateAfterMutation("token")).resolves.toBeUndefined();
    expect(warn).toHaveBeenCalledWith(expect.stringContaining("403"));
  });

  it("times out a stalled request instead of hanging a successful admin action", async () => {
    vi.useFakeTimers();
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {});
    const fetchMock = vi.fn((_url: string, init: RequestInit) => new Promise<Response>((_resolve, reject) => {
      init.signal?.addEventListener("abort", () => reject(init.signal?.reason));
    }));
    vi.stubGlobal("fetch", fetchMock);

    const pending = revalidateAfterMutation("token");
    await vi.advanceTimersByTimeAsync(REVALIDATION_TIMEOUT_MS);
    await expect(pending).resolves.toBeUndefined();

    expect(warn).toHaveBeenCalledOnce();
    const [, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(init.signal?.aborted).toBe(true);
  });
});
