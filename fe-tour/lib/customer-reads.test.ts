import { afterEach, describe, expect, it, vi } from "vitest";

function jsonResponse(data: unknown) {
  return new Response(JSON.stringify({
    success: true, message: "Success", data, timestamp: "2026-12-01T00:00:00",
  }), { status: 200, headers: { "Content-Type": "application/json" } });
}

afterEach(() => { vi.unstubAllGlobals(); });


describe("customer reads", () => {
  it("getMyRefunds scopes the request to the signed-in account", async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse([]));
    vi.stubGlobal("fetch", fetchMock);

    const { getMyRefunds } = await import("./api");
    await getMyRefunds("legacy-token", 30);

    expect(fetchMock).toHaveBeenCalledExactlyOnceWith(
      expect.stringMatching(/\/api\/refunds\/me\?bookingId=30$/),
      expect.objectContaining({ method: "GET", credentials: "include" }),
    );
  });

  it("getMyInvoiceByBooking uses the owner-scoped lookup", async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ id: 5, bookingId: 30 }));
    vi.stubGlobal("fetch", fetchMock);

    const { getMyInvoiceByBooking } = await import("./api");
    await getMyInvoiceByBooking("legacy-token", 30);

    expect(fetchMock).toHaveBeenCalledExactlyOnceWith(
      expect.stringMatching(/\/api\/invoices\/me\/by-booking\/30$/),
      expect.objectContaining({ method: "GET", credentials: "include" }),
    );
  });
});
