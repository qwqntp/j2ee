import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { revalidateTag } from "next/cache";
import { API_BASE_URL } from "../../../lib/api-base";
import { POST } from "./route";

vi.mock("next/cache", () => ({ revalidateTag: vi.fn() }));

function jsonRequest(body: unknown, token?: string): Request {
  return new Request("http://localhost/api/revalidate", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(body),
  });
}

function meResponse(roleName: string): Response {
  return Response.json({
    success: true,
    message: "Success",
    data: { id: 1, username: "admin", email: null, roleName },
    timestamp: "2026-11-28T00:00:00",
  });
}

beforeEach(() => {
  vi.mocked(revalidateTag).mockClear();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("POST /api/revalidate authorization", () => {
  it("invalidates immediately for a backend-verified ROLE_ADMIN", async () => {
    const fetchMock = vi.fn().mockResolvedValue(meResponse("ROLE_ADMIN"));
    vi.stubGlobal("fetch", fetchMock);

    const response = await POST(jsonRequest({ tourId: 7 }, "admin-token"));

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ revalidated: true, tags: ["tours", "tour-7"] });
    expect(fetchMock).toHaveBeenCalledExactlyOnceWith(
      `${API_BASE_URL}/api/auth/me`,
      expect.objectContaining({
        method: "GET",
        headers: expect.objectContaining({ Authorization: "Bearer admin-token" }),
        cache: "no-store",
      }),
    );
    expect(revalidateTag).toHaveBeenCalledTimes(2);
    expect(revalidateTag).toHaveBeenCalledWith("tours", { expire: 0 });
    expect(revalidateTag).toHaveBeenCalledWith("tour-7", { expire: 0 });
  });

  it("rejects a caller without a bearer token before contacting the backend", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);

    const response = await POST(jsonRequest({}));

    expect(response.status).toBe(401);
    expect(fetchMock).not.toHaveBeenCalled();
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("rejects a valid token whose backend role is not ROLE_ADMIN", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(meResponse("ROLE_USER")));

    const response = await POST(jsonRequest({}, "user-token"));

    expect(response.status).toBe(403);
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("propagates a rejected/expired token from the backend", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 401 })));

    const response = await POST(jsonRequest({}, "expired-token"));

    expect(response.status).toBe(401);
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("returns 503 when the backend auth check is unavailable", async () => {
    vi.stubGlobal("fetch", vi.fn(() => Promise.reject(new Error("ECONNREFUSED"))));

    const response = await POST(jsonRequest({}, "admin-token"));

    expect(response.status).toBe(503);
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("returns 502 for an unexpected backend failure", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 500 })));

    const response = await POST(jsonRequest({}, "admin-token"));

    expect(response.status).toBe(502);
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("accepts a token supplied in the body by the mutation helper", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(meResponse("ROLE_ADMIN")));

    const response = await POST(jsonRequest({ token: "body-token" }));

    expect(response.status).toBe(200);
    expect(revalidateTag).toHaveBeenCalledWith("tours", { expire: 0 });
  });

  it("does not let callers choose arbitrary cache tags", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);

    const response = await POST(jsonRequest({ tourId: "tours" }, "admin-token"));

    expect(response.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("rejects malformed JSON without invalidating anything", async () => {
    const response = await POST(new Request("http://localhost/api/revalidate", {
      method: "POST",
      body: "not json",
    }));

    expect(response.status).toBe(400);
    expect(revalidateTag).not.toHaveBeenCalled();
  });
});
