import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  ApiError,
  apiRequest,
  deleteAdminTour,
  formatApiError,
  parseApiFieldErrors,
  tourDurationError,
  validateTourImageUrls,
} from "./api";
import { buildInvoiceListQuery, toInvoiceStatusParam } from "./admin-invoices";

afterEach(() => {
  vi.unstubAllGlobals();
});

function source(path: string): string {
  return readFileSync(resolve(process.cwd(), path), "utf8");
}

function installWindow() {
  vi.stubGlobal("window", {
    addEventListener: vi.fn(),
    localStorage: {
      getItem: () => null,
      setItem: vi.fn(),
      removeItem: vi.fn(),
    },
  });
}

describe("validation field errors", () => {
  it("expands field errors into the ApiError message without duplicating them", () => {
    const error = new ApiError(400, "Validation failed", null, {
      name: "must not be blank",
      durationDays: "must be at least 1",
    });
    expect(error.message).toBe(
      "Validation failed: name: must not be blank; durationDays: must be at least 1",
    );
    expect(error.fieldErrors).toEqual({
      name: "must not be blank",
      durationDays: "must be at least 1",
    });
    expect(formatApiError(error, "Fallback")).toBe(error.message);
    expect(formatApiError(new Error("boom"), "Fallback")).toBe("Fallback");
  });

  it("only accepts a non-empty string map as field errors", () => {
    expect(parseApiFieldErrors({ name: "required" })).toEqual({ name: "required" });
    expect(parseApiFieldErrors(null)).toBeNull();
    expect(parseApiFieldErrors({})).toBeNull();
    expect(parseApiFieldErrors(["name"])).toBeNull();
    expect(parseApiFieldErrors({ name: 3 })).toBeNull();
  });

  it("surfaces 400 field errors from the API envelope", async () => {
    installWindow();
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(JSON.stringify({
      success: false,
      message: "Validation failed",
      data: { name: "must not be blank" },
      timestamp: "2026-11-24T00:00:00",
    }), { status: 400, headers: { "Content-Type": "application/json" } })));

    await expect(apiRequest("/api/admin/tours", { method: "POST", body: {} }))
      .rejects.toMatchObject({
        status: 400,
        fieldErrors: { name: "must not be blank" },
        message: "Validation failed: name: must not be blank",
      });
  });
});

describe("deleteAdminTour", () => {
  it("calls DELETE /api/admin/tours/{id} and accepts the empty deleted payload", async () => {
    installWindow();
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify({
      success: true, message: "Deleted", data: null, timestamp: "2026-11-24T00:00:00",
    }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    await deleteAdminTour("token", 7);

    expect(String(fetchMock.mock.calls[0][0])).toContain("/api/admin/tours/7");
    expect(fetchMock.mock.calls[0][1]).toMatchObject({ method: "DELETE" });
  });
});

describe("invoice VOID filter", () => {
  it("accepts VOID as a status param", () => {
    expect(toInvoiceStatusParam("VOID")).toBe("VOID");
    expect(buildInvoiceListQuery({ page: 0, size: 10, status: "VOID" }))
      .toBe("page=0&size=10&status=VOID");
  });
});

describe("tour form validation", () => {
  it("requires a whole-number duration of at least 1 when set", () => {
    expect(tourDurationError("")).toBeNull();
    expect(tourDurationError("3")).toBeNull();
    expect(tourDurationError(" 2 ")).toBeNull();
    expect(tourDurationError("0")).toMatch(/at least 1/);
    expect(tourDurationError("-2")).toMatch(/at least 1/);
    expect(tourDurationError("1.5")).toMatch(/at least 1/);
  });

  it("requires every image URL to be http(s) and at most 512 characters", () => {
    expect(validateTourImageUrls([])).toBeNull();
    expect(validateTourImageUrls(["https://example.com/a.jpg", "http://cdn.example.com/b.png"])).toBeNull();
    expect(validateTourImageUrls(["ftp://example.com/a.jpg"])).toMatch(/valid http/);
    expect(validateTourImageUrls(["not a url"])).toMatch(/valid http/);
    const longUrl = "https://example.com/" + "a".repeat(510);
    expect(validateTourImageUrls([longUrl])).toMatch(/512/);
  });
});

describe("admin list and form wiring", () => {
  it("adds tour delete with confirmation and duration min=1", () => {
    const tours = source("components/admin-tours.tsx");
    expect(tours).toContain("deleteAdminTour");
    expect(tours).toContain("Delete tour?");
    expect(tours).toContain("min={1}");
    expect(tours).toContain("validateTourImageUrls");
  });

  it("offers VOID in the invoice status filter and query schema", () => {
    const invoices = source("components/admin-invoices.tsx");
    expect(invoices).toContain('"VOID"');
    expect(invoices).toContain('UNPAID", "VOID');
  });

  it("defaults admin-created accounts to verified", () => {
    expect(source("components/admin/admin-account-editor.tsx"))
      .toMatch(/account \? \(account\.emailVerified \?\? 0\) : 1/);
  });

  it("makes account search explicitly page-local", () => {
    const accounts = source("components/admin-accounts.tsx");
    expect(accounts).toContain("accounts loaded on this page");
    expect(accounts).toContain("may be on another page");
  });

  it("hides the server promotion total while lifecycle filtering is page-local", () => {
    const promotions = source("components/admin-promotions.tsx");
    expect(promotions).toContain('lifecycle === "All"');
    expect(promotions).toContain("shown on this page");
    expect(promotions).toContain("formatApiError");
  });

  it("hides dashboard stats for an invalid date range", () => {
    const dashboard = source("components/admin-dashboard.tsx");
    expect(dashboard).toContain("from > to");
    expect(dashboard).toContain("!rangeInvalid");
    expect(dashboard).toContain("Stats are hidden until a valid date range is selected.");
  });

  it("uses the shared field-error helper in the catalog form", () => {
    expect(source("components/admin-catalog.tsx")).toContain("formatApiError");
  });

  it.each([
    ["app/admin/audit/page.tsx", "Admin audit log"],
    ["app/admin/customers/page.tsx", "Admin customers"],
    ["app/admin/customers/[id]/page.tsx", "Admin customer"],
    ["app/admin/departures/page.tsx", "Admin departures"],
    ["app/admin/departures/[id]/passengers/page.tsx", "Admin departure passengers"],
    ["app/admin/payments/page.tsx", "Admin payments"],
    ["app/admin/[...missing]/page.tsx", "Admin page not found"],
  ])("%s carries a metadata title", (file, title) => {
    const page = source(file);
    expect(page).toContain("export const metadata");
    expect(page).toContain("title: \"" + title + "\"");
  });
});
