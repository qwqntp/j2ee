import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { EmptyState } from "../components/empty-state";
import { invoiceNotice, invoiceUiState } from "./invoice-lookup";

const found = { id: 5, bookingId: 7 };

describe("invoice view states", () => {
  it("treats a found by-booking invoice as ready with no notice", () => {
    expect(invoiceUiState(found)).toBe("ready");
    expect(invoiceNotice(invoiceUiState(found), null)).toBeNull();
  });

  it("treats an absent by-booking invoice as missing, not printable", () => {
    const state = invoiceUiState(null);
    expect(state).toBe("missing");
    expect(invoiceNotice(state, null)).toMatchObject({
      title: "Invoice not found",
      description: expect.stringContaining("Invoices are created once payment is received"),
    });
  });

  it("surfaces a failed request as an error with the API message", () => {
    const state = invoiceUiState(null, { error: "Service unavailable" });
    expect(state).toBe("error");
    expect(invoiceNotice(state, "Service unavailable")).toEqual({
      title: "Could not load the invoice",
      description: "Service unavailable",
    });
  });

  it("renders missing and error notices as visible empty states", () => {
    for (const [state, message] of [["missing", null], ["error", "Network down"]] as const) {
      const notice = invoiceNotice(state, message);
      expect(notice).not.toBeNull();
      const html = renderToStaticMarkup(createElement(EmptyState, {
        ...notice!,
        action: { href: "/my-trips/7", label: "Back to trip details" },
      }));
      expect(html).toContain(notice!.title);
      expect(html).toContain(notice!.description);
      expect(html).toContain('href="/my-trips/7"');
    }
  });
});
