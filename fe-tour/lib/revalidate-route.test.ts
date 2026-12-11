import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const { revalidateTag } = vi.hoisted(() => ({ revalidateTag: vi.fn() }));
vi.mock("next/cache", () => ({ revalidateTag }));

import { POST } from "../app/api/admin/revalidate/route";

function envelope(data: unknown, status = 200) {
  return new Response(JSON.stringify({ success: status < 400, message: "ok", data, timestamp: "" }),
    { status, headers: { "Content-Type": "application/json" } });
}

function request(body: unknown, cookie = "access_token=abc") {
  return new Request("http://localhost/api/admin/revalidate", {
    method: "POST",
    headers: { "Content-Type": "application/json", Cookie: cookie },
    body: JSON.stringify(body),
  });
}

describe("admin revalidate route handler", () => {
  beforeEach(() => { revalidateTag.mockClear(); });
  afterEach(() => { vi.unstubAllGlobals(); });

  it("rejects non-admin callers without revalidating", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(envelope({
      id: 1, username: "user01", roleName: "ROLE_USER",
    })));

    const response = await POST(request({ tourId: 7 }));

    expect(response.status).toBe(403);
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("revalidates the catalogue and tour tags for an admin", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(envelope({
      id: 2, username: "admin", roleName: "ROLE_ADMIN",
    })));

    const response = await POST(request({ tourId: 7 }));

    expect(response.status).toBe(200);
    expect(revalidateTag).toHaveBeenCalledWith("tours", { expire: 0 });
    expect(revalidateTag).toHaveBeenCalledWith("tour-7", { expire: 0 });
  });

  it("does not revalidate when the identity lookup fails", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(envelope(null, 401)));

    const response = await POST(request({ tourId: 7 }));

    expect(response.status).toBe(401);
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("accepts a bearer revalidate token when no cookie identity is present", async () => {
    const fetchMock = vi.fn((_url: string, init?: RequestInit) => {
      const headers = new Headers(init?.headers);
      const isAdmin = headers.get("authorization") === "Bearer rt-token";
      return Promise.resolve(envelope(
        isAdmin ? { id: 2, username: "admin", roleName: "ROLE_ADMIN" } : null,
        isAdmin ? 200 : 401));
    });
    vi.stubGlobal("fetch", fetchMock);

    const response = await POST(new Request("http://localhost/api/admin/revalidate", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer rt-token" },
      body: JSON.stringify({}),
    }));

    expect(response.status).toBe(200);
    expect(revalidateTag).toHaveBeenCalledWith("tours", { expire: 0 });
  });
});
