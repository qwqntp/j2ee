import { afterEach, describe, expect, it, vi } from "vitest";
import { listAuditLogs } from "./api";

function jsonResponse(data: unknown) {
  return new Response(JSON.stringify({
    success: true, message: "Success", data, timestamp: "2026-12-01T00:00:00",
  }), { status: 200, headers: { "Content-Type": "application/json" } });
}

afterEach(() => { vi.unstubAllGlobals(); });

describe("admin audit reads", () => {
  it("requests the admin audit page with paging", async () => {
    const urls: unknown[] = [];
    const fetchMock = vi.fn(async (input: unknown) => {
      urls.push(input);
      return jsonResponse({ content: [], number: 1, size: 20,
        totalElements: 0, totalPages: 0, last: true, hasNext: false, hasPrevious: true });
    });
    vi.stubGlobal("fetch", fetchMock);

    await listAuditLogs("admin-token", 1, 20);

    expect(fetchMock).toHaveBeenCalled();
    expect(String(urls[0])).toContain("/api/admin/audit?page=1&size=20");
  });
});
